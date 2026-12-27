# SPEC-006 — Virement groupé

| Champ | Valeur |
|---|---|
| Statut | In Progress |
| Module(s) | `payments`, `ledger` |
| Phase / semaine | Phase 1 / S3 |
| Implémenté par | Mixte : 🧠 logique d'exécution (`payments/application`), Claude : API, validation, UI, tests |
| Dépend de | SPEC-004, SPEC-005 |
| ADR liés | [0005](../adr/0005-bulk-transfer-all-or-nothing.md), [0012](../adr/0012-pessimistic-ledger-locking.md) |

## 1. Contexte et objectif
Envoyer de l'argent à plusieurs bénéficiaires en une opération (ex. rembourser 5 amis après un voyage).
Décision clé : **tout ou rien** ou **exécution partielle** ? → à trancher dans l'ADR-0005. Cette spec propose le **tout ou rien** par défaut.

## 2. User stories
- En tant que **client**, je veux envoyer des montants différents à plusieurs comptes NovaBank en une seule validation.
- En tant que **client**, je veux savoir précisément ce qui a été exécuté.

## 3. Critères d'acceptation
- [ ] **AC-1** — Given 2 à 50 lignes valides et un solde suffisant pour le total, When `POST /api/v1/bulk-transfers`, Then **une seule écriture ledger** (1 débit total + N crédits) est passée, statut `EXECUTED`, N lignes `EXECUTED`.
- [ ] **AC-2** — Given une ligne invalide (IBAN inconnu, montant ≤ 0), When on soumet, Then **rien n'est exécuté**, `422` avec la liste des erreurs **par ligne** (`lines[3].iban: BENEFICIARY_NOT_FOUND`).
- [ ] **AC-3** — Given un total supérieur au solde, Then `REJECTED (INSUFFICIENT_FUNDS)`, aucun débit.
- [ ] **AC-4** — Given un total > 500 € ou > 10 lignes, Then statut `PENDING_SCA` ; confirmation via `POST /api/v1/bulk-transfers/{id}/confirm` après step-up MFA.
- [ ] **AC-5** — Given la même `Idempotency-Key`, Then même réponse, aucun nouveau débit.
- [ ] **AC-6** — Given le plafond journalier, Then le **total** du lot compte dans le plafond.
- [ ] **AC-7** — Given deux lignes vers le même IBAN, Then elles sont acceptées mais signalées (`warnings[]`) dans la réponse de prévisualisation.
- [ ] **AC-8** — `POST /api/v1/bulk-transfers/preview` valide sans rien créer et renvoie total, frais (0), warnings et erreurs.
- [x] **AC-9** — Web : tableau éditable (ajouter/supprimer une ligne), import CSV `iban;montant;libellé`, prévisualisation, confirmation, résultat ligne par ligne.

## 4. Contrat API
```yaml
paths:
  /api/v1/bulk-transfers/preview:
    post:
      summary: Validation sans exécution (même corps que la création)
      responses:
        "200": { description: "total, fees, warnings[], errors[] ; une ligne invalide n'est pas une erreur HTTP" }
        "400": { description: "Corps invalide, moins de 2 ou plus de 50 lignes" }
        "404": { description: "ACCOUNT_NOT_FOUND" }
        "422": { description: "ACCOUNT_NOT_ACTIVE" }
  /api/v1/bulk-transfers:
    post:
      parameters:
        - { in: header, name: Idempotency-Key, required: true, schema: { type: string, format: uuid } }
      requestBody:
        content:
          application/json:
            schema:
              required: [sourceAccountId, lines]
              properties:
                sourceAccountId: { type: string, format: uuid }
                label:           { type: string, maxLength: 140 }
                lines:
                  type: array
                  minItems: 2
                  maxItems: 50
                  items:
                    required: [iban, amount]
                    properties:
                      iban:   { type: string }
                      amount: { $ref: "#/components/schemas/Money" }
                      label:  { type: string, maxLength: 140 }
      responses:
        "201": { description: "EXECUTED, ou REJECTED faute de solde" }
        "400": { description: "Corps invalide, moins de 2 ou plus de 50 lignes, Idempotency-Key absente" }
        "401": { description: "STEP_UP_REQUIRED : lot PENDING_SCA, son identifiant dans bulkTransferId" }
        "404": { description: "ACCOUNT_NOT_FOUND" }
        "422": { description: "INVALID_LINES (détail dans errors[]), DAILY_LIMIT_EXCEEDED, ACCOUNT_NOT_ACTIVE ou IDEMPOTENCY_KEY_REUSED" }
  /api/v1/bulk-transfers/{bulkTransferId}:
    get:
      summary: Statut global + statut par ligne
      responses:
        "200": { description: "Le lot et ses lignes, IBAN masqués" }
        "404": { description: "BULK_TRANSFER_NOT_FOUND" }
  /api/v1/bulk-transfers/{bulkTransferId}/confirm:
    post:
      summary: Confirmation après SCA
      parameters:
        - { in: header, name: Idempotency-Key, required: true, schema: { type: string, format: uuid } }
      responses:
        "200": { description: "EXECUTED, REJECTED ou EXPIRED ; un lot déjà terminé est renvoyé tel quel" }
        "400": { description: "Idempotency-Key absente" }
        "401": { description: "Step-up toujours requis" }
        "404": { description: "BULK_TRANSFER_NOT_FOUND" }
        "409": { description: "CONCURRENT_UPDATE : le lot vient d'expirer, relire son statut" }
        "422": { description: "IDEMPOTENCY_KEY_REUSED" }
```

## 5. Modèle de données
Schéma `payments` : `bulk_transfer(id, customer_id, source_ledger_account_id, total_amount, currency, label, status, rejection_code, line_count, journal_entry_id, created_at, executed_at, version)`,
`bulk_transfer_line(id, bulk_transfer_id FK, line_no, target_ledger_account_id, iban_masked, amount, label, status, error_code)`.

## 6. Événements
`BulkTransferExecuted` (avec lignes), `BulkTransferRejected` → `notifications`, `audit`.
Comme pour SPEC-004, `BulkTransferPendingSca`, `BulkTransferExpired` et `BulkTransferRefused` (demande ou prévisualisation refusée, avec le nombre d'IBAN inconnus) → `audit`. Le ledger publie un seul `LedgerEntryPosted` → `transactions` crée 1 ligne débit (total, libellé « Virement groupé (N) ») + 1 ligne crédit par bénéficiaire.

## 7. Règles métier et cas limites
- Verrouillage : tous les comptes de l'écriture, triés par ID (ADR-0012). Ne verrouiller que la source ne suffit pas : un crédit met à jour le solde du bénéficiaire, et deux lots croisés pourraient se bloquer.
- Un bénéficiaire peut être soi-même (autre compte) : autorisé.
- Lignes au-delà de 2 décimales : erreur de la ligne, pas arrondi silencieux.
- **Codes par ligne** : `BENEFICIARY_NOT_FOUND`, `SAME_ACCOUNT`, `ACCOUNT_NOT_ACTIVE` (compte du client seulement), `INVALID_AMOUNT`, `TOO_MANY_DECIMALS` ; avertissement `DUPLICATE_BENEFICIARY`. Les chemins comptent à partir de 0 (`lines[0]`), `lineNo` à partir de 1.
- **Libellés** : le bénéficiaire voit le libellé du lot. Celui de la ligne reste visible par l'émetteur seulement.
- **Historique** : deux lignes vers le même compte y donnent un seul crédit, de leur somme.
- **Confirmation** : source, bénéficiaires, plafond et solde sont contrôlés à nouveau. Si un bénéficiaire a été clôturé, tout le lot est `REJECTED` et `errorCode` désigne sa ligne. Un compte bloqué entre-temps est crédité, comme pour un virement simple.
- **Prévisualisation** : elle contrôle les lignes et le compte source, mais ni le solde ni le plafond. Un lot sans erreur peut donc encore être refusé.
- Expiration, idempotence et réponses rejouées : mêmes règles que SPEC-004 §7.

## 8. Exigences non fonctionnelles
Test de charge : 20 lots concurrents de 50 lignes sur le même compte source — aucun solde négatif, aucun deadlock.

## 9. UI
Import CSV avec rapport d'erreurs par ligne avant envoi ; total toujours visible.

- `/bulk-transfers/new` : saisie ou import, puis récapitulatif. `/bulk-transfers/:id` : résultat, et retour après l'OTP.
- Un fichier CSV est importé en entier ou pas du tout. S'il a un en-tête, ses colonnes doivent être dans l'ordre `iban;montant;libellé`.

## 10. Hors périmètre
Exécution partielle (sauf si l'ADR-0005 la retient), virements groupés programmés, IBAN externes.

## 11. Notes pour l'implémentation
ADR-0005 : comparer « une écriture à N+1 postings » vs « N écritures dans une transaction » (lisibilité, audit, extourne).
