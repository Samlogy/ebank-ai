# SPEC-006 — Virement groupé

| Champ | Valeur |
|---|---|
| Statut | Ready |
| Module(s) | `payments`, `ledger` |
| Phase / semaine | Phase 1 / S3 |
| Implémenté par | Mixte : 🧠 logique d'exécution (`payments/application`), Claude : API, validation, UI, tests |
| Dépend de | SPEC-004, SPEC-005 |
| ADR liés | 0005 (à écrire) |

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
- [ ] **AC-9** — Web : tableau éditable (ajouter/supprimer une ligne), import CSV `iban;montant;libellé`, prévisualisation, confirmation, résultat ligne par ligne.

## 4. Contrat API
```yaml
paths:
  /api/v1/bulk-transfers/preview:
    post: { summary: Validation sans exécution }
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
  /api/v1/bulk-transfers/{bulkId}:
    get: { summary: Statut global + statut par ligne }
  /api/v1/bulk-transfers/{bulkId}/confirm:
    post: { summary: Confirmation après SCA }
```

## 5. Modèle de données
Schéma `payments` : `bulk_transfer(id, customer_id, source_ledger_account_id, total_amount, currency, label, status, line_count, journal_entry_id, created_at, executed_at, version)`,
`bulk_transfer_line(id, bulk_transfer_id FK, line_no, target_ledger_account_id, iban_masked, amount, label, status, error_code)`.

## 6. Événements
`BulkTransferExecuted` (avec lignes), `BulkTransferRejected` → `notifications`, `audit`. Le ledger publie un seul `LedgerEntryPosted` → `transactions` crée 1 ligne débit (total, libellé « Virement groupé (N) ») + 1 ligne crédit par bénéficiaire.

## 7. Règles métier et cas limites
- Verrouillage : uniquement le compte source (les crédits n'ont pas besoin de verrou de solde).
- Un bénéficiaire peut être soi-même (autre compte) : autorisé.
- Lignes au-delà de 2 décimales : erreur de la ligne, pas arrondi silencieux.

## 8. Exigences non fonctionnelles
Test de charge : 20 lots concurrents de 50 lignes sur le même compte source — aucun solde négatif, aucun deadlock.

## 9. UI
Import CSV avec rapport d'erreurs par ligne avant envoi ; total toujours visible.

## 10. Hors périmètre
Exécution partielle (sauf si l'ADR-0005 la retient), virements groupés programmés, IBAN externes.

## 11. Notes pour l'implémentation
ADR-0005 : comparer « une écriture à N+1 postings » vs « N écritures dans une transaction » (lisibilité, audit, extourne).
