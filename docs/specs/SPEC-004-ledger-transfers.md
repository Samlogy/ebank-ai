# SPEC-004 — Ledger en double entrée et virements internes

| Champ | Valeur |
|---|---|
| Statut | In Review |
| Module(s) | `ledger`, `payments` |
| Phase / semaine | Phase 1 / S2 |
| Implémenté par | Claude, à la demande du développeur le 26/12/2026 (les zones 🧠 restent réservées pour les autres specs) |
| Dépend de | SPEC-003 |
| ADR liés | 0002, 0012 |

## 1. Contexte et objectif
Tout mouvement d'argent est une **écriture comptable** (`JournalEntry`) composée d'au moins deux **postings**
dont la somme est **zéro**. Le solde d'un compte = somme de ses postings. Un virement est un **ordre de paiement**
avec un cycle de vie, qui produit une écriture quand il est exécuté.

## 2. User stories
- En tant que **client**, je veux virer de l'argent vers un autre compte NovaBank (le mien ou celui d'un tiers via son IBAN).
- En tant que **client**, je veux déplacer de l'argent entre mon compte et mes pockets.
- En tant que **client**, je veux qu'un double-clic ne débite jamais deux fois.

## 3. Critères d'acceptation

### Ledger
- [x] **AC-1** — Given une écriture dont la somme des postings ≠ 0, When on la passe, Then exception de domaine, rien n'est persisté.
- [x] **AC-2** — Given un compte, When on demande son solde, Then il est égal à la somme de ses postings (vérifié par un test qui compare la projection `ledger_balance` au recalcul complet).
- [x] **AC-3** — Given une écriture passée, Then aucune opération ne peut la modifier ni la supprimer (pas de méthode, et un trigger qui refuse `UPDATE`, `DELETE` et `TRUNCATE` en base, comme pour `audit`).
- [x] **AC-4** — Given une écriture à annuler, When on l'extourne, Then une **nouvelle** écriture inverse liée (`reversal_of`) est créée.

### Virements
- [x] **AC-5** — Given un solde de 100 €, When `POST /api/v1/transfers` de 30 € vers un compte NovaBank valide, Then statut `EXECUTED`, solde source 70 €, solde cible +30 €, une seule écriture à 2 postings, événement `TransferExecuted`.
- [x] **AC-6** — Given la même `Idempotency-Key` et le même corps, When la requête est rejouée, Then la **même réponse** est renvoyée, sans nouveau débit. Même clé avec un corps différent → `422 IDEMPOTENCY_KEY_REUSED`.
- [x] **AC-7** — Given un solde de 100 €, When **50 virements concurrents de 10 €** sont envoyés, Then exactement 10 sont `EXECUTED`, 40 `REJECTED (INSUFFICIENT_FUNDS)`, et le solde final est 0 € — jamais négatif.
- [x] **AC-8** — Given un montant ≤ 0, plus de 2 décimales, ou une devise ≠ EUR, Then `400`.
- [x] **AC-9** — Given un virement qui dépasse le plafond journalier (2 000 € par défaut), Then `422 DAILY_LIMIT_EXCEEDED`.
- [x] **AC-10** — Given un virement **> 500 €**, When la session n'a pas été authentifiée avec OTP (`acr` insuffisant), Then statut `PENDING_SCA` et réponse `401` avec `WWW-Authenticate` indiquant le step-up ; après ré-authentification OTP, `POST /api/v1/transfers/{id}/confirm` l'exécute.
- [x] **AC-11** — Given un virement compte → pocket (ou inverse) du même client, Then il passe par le même mécanisme (écriture ledger), sans SCA ni plafond.
- [x] **AC-12** — Given un compte source `FROZEN` ou `CLOSED`, Then `422 ACCOUNT_NOT_ACTIVE`.
- [x] **AC-13** — Given un IBAN cible inexistant chez NovaBank, Then `422 BENEFICIARY_NOT_FOUND` (les virements externes viendront plus tard).
- [x] **AC-14** — Web : formulaire de virement (compte source, IBAN ou pocket cible, montant, libellé), écran de confirmation récapitulatif, gestion du step-up, génération de l'`Idempotency-Key` **une fois par formulaire** (pas par clic).

## 4. Contrat API
```yaml
paths:
  /api/v1/transfers:
    post:
      parameters:
        - { in: header, name: Idempotency-Key, required: true, schema: { type: string, format: uuid } }
      requestBody:
        content:
          application/json:
            schema:
              required: [sourceAccountId, target, amount]
              properties:
                sourceAccountId: { type: string, format: uuid }
                sourcePocketId:  { type: string, format: uuid }
                target:
                  oneOf:
                    - { properties: { type: { const: IBAN },   iban: { type: string } } }
                    - { properties: { type: { const: POCKET }, pocketId: { type: string, format: uuid } } }
                    - { properties: { type: { const: OWN_ACCOUNT }, accountId: { type: string, format: uuid } } }
                amount:   { $ref: "#/components/schemas/Money" }
                label:    { type: string, maxLength: 140 }
      responses:
        "201": { description: "Virement EXECUTED, ou REJECTED faute de solde" }
        "400": { description: "Corps ou montant invalide, Idempotency-Key absente" }
        "401": { description: "Step-up requis : virement PENDING_SCA, son identifiant dans transferId, en-tête WWW-Authenticate" }
        "404": { description: "ACCOUNT_NOT_FOUND ou POCKET_NOT_FOUND" }
        "422": { description: "DAILY_LIMIT_EXCEEDED, ACCOUNT_NOT_ACTIVE, BENEFICIARY_NOT_FOUND, SAME_ACCOUNT ou IDEMPOTENCY_KEY_REUSED" }
  /api/v1/transfers/{transferId}:
    get: { summary: Statut d'un virement }
  /api/v1/transfers/{transferId}/confirm:
    post:
      summary: Confirmer après SCA
      parameters:
        - { in: header, name: Idempotency-Key, required: true, schema: { type: string, format: uuid } }
      responses:
        "200": { description: "EXECUTED, REJECTED ou EXPIRED ; un virement déjà terminé est renvoyé tel quel" }
        "401": { description: "Step-up toujours requis" }
        "404": { description: "TRANSFER_NOT_FOUND" }
        "409": { description: "CONCURRENT_UPDATE : le virement vient d'expirer, relire son statut" }
        "422": { description: "IDEMPOTENCY_KEY_REUSED" }
```

## 5. Modèle de données
Schéma `ledger` :
- `ledger_account(id, owner_type[CUSTOMER_ACCOUNT|POCKET|BANK_INTERNAL], owner_id, currency, created_at)`
- `journal_entry(id, type, reference_type, reference_id, description, reversal_of, occurred_at)` — **insert only**
- `posting(id, journal_entry_id FK, ledger_account_id FK, amount NUMERIC(19,4) signé, currency)` — **insert only**
- `ledger_balance(ledger_account_id PK, balance NUMERIC(19,4), version)` — projection mise à jour **dans la même transaction**

Schéma `payments` :
- `transfer(id, customer_id, kind[TRANSFER|POCKET_MOVE], source_ledger_account_id, target_ledger_account_id, target_name, amount, currency, label, status, rejection_code, journal_entry_id, created_at, executed_at, version)`
- `idempotency_key(key, customer_id, request_hash, response_status, response_body JSONB, created_at)` — PK (`customer_id`, `key`), purge après 24 h

## 6. Événements
- `ledger` publie **`LedgerEntryPosted`** (`entryId`, `type`, `reversalOf`, `referenceType/Id`, `description`, `postings[]`, `metadata` ex. commerçant, `occurredAt`) pour **chaque** écriture → consommé par `transactions` (SPEC-005) et `audit`.
- `payments` publie `TransferExecuted`, `TransferRejected`, `TransferPendingSca`, `TransferExpired` → `notifications`, `audit`.
- `payments` publie aussi `TransferRefused` (client et code, sans IBAN) quand une demande est refusée sans virement enregistré → `audit`.
- SPEC-010 ajoutera le statut `PENDING_CONFIRMATION` (virement préparé par l'IA) : garder la machine d'états extensible.

## 7. Règles métier et cas limites
- **Concurrence** : verrou pessimiste (`SELECT … FOR UPDATE`) sur les lignes `ledger_balance` concernées, **toujours dans le même ordre (tri par ID) pour éviter les deadlocks**. Alternative à étudier et documenter en ADR : verrouillage optimiste + retry.
- Contrôle de solde sur la projection verrouillée, pas sur un cache.
- Statuts : `CREATED → PENDING_SCA → EXECUTED | REJECTED | EXPIRED` (un `PENDING_SCA` expire après 10 min).
- Plafond journalier : somme des virements `EXECUTED` sortants des dernières 24 h glissantes (hors mouvements vers ses propres pockets).
- **Trigger et non `REVOKE`** : un superutilisateur (cas du poste local) ignore le `REVOKE`. Pour un propriétaire ordinaire, il bloque aussi l'insertion des postings, car la clé étrangère verrouille `journal_entry`, ce qui demande le droit `UPDATE`.
- Codes d'erreur du ledger : `ENTRY_NOT_BALANCED`, `LEDGER_ACCOUNT_NOT_FOUND`, `INSUFFICIENT_FUNDS`, `CURRENCY_MISMATCH`, `ENTRY_NOT_FOUND`, `ENTRY_ALREADY_REVERSED`, `ENTRY_NOT_REVERSIBLE`. Une écriture ne s'extourne qu'une fois, et une extourne ne s'extourne pas : on passe une nouvelle écriture.
- Seul un compte `BANK_INTERNAL` peut être négatif. Une extourne est donc refusée (`INSUFFICIENT_FUNDS`) si le bénéficiaire a déjà dépensé l'argent.
- **Step-up (AC-10)** : la réponse est un `401`, dont le corps contient l'identifiant du virement `PENDING_SCA`, nécessaire pour le confirmer.
- **Virements refusés** : un solde insuffisant donne `201` avec un virement `REJECTED` enregistré. Un plafond dépassé, un compte inactif ou un IBAN inconnu donnent `422`, sans virement enregistré.
- **Refus du ledger** : il annule toute la transaction de l'appelant. `payments` enregistre donc le virement `REJECTED` dans une autre transaction.
- **File d'attente par client** : un virement prend le même verrou que l'ouverture et la clôture des comptes et pockets (`AccountDirectory.lock`). L'idempotence, le plafond et la clôture d'une pocket se contrôlent ainsi sans course.
- **Mouvement de pocket** (`POCKET_MOVE`, AC-11) : les deux côtés appartiennent au client, et l'un est une pocket. Une pocket qui paie un tiers suit les règles normales.
- **Idempotence** : les réponses `201` et `401` sont rejouées à l'identique pendant 24 h. Les refus `4xx` sans virement sont réévalués. La confirmation suit la même règle, sauf son `401`, qui n'est pas mémorisé : la même clé ressert après la saisie du code.
- **Virement expiré** : pour recommencer, il faut une nouvelle clé. L'ancienne redonne l'identifiant du virement expiré.
- **Confirmation** : le compte source, le bénéficiaire, le plafond et le solde sont contrôlés à nouveau. Un refus donne un virement `REJECTED`.
- **Authentification forte** : `acr = otp`, valable pour toute la session web. Keycloak redemande un code à chaque step-up ; le premier fait enrôler l'application OTP.
- **Seuil OTP non cumulatif** : il porte sur chaque virement (AC-10). Quatre virements de 500 € passent donc sans code, dans la limite du plafond journalier.
- **`targetName`** : ce que le client voit avant de confirmer. C'est le libellé de son propre compte ou de sa pocket, ou l'IBAN masqué quand la cible est donnée par IBAN.
- **Mot de passe oublié** : le flux Keycloak ne propose pas de remplacer l'OTP. L'accès à la boîte mail suffirait sinon à contourner le step-up.
- **Bénéficiaire** : un compte clôturé donne `BENEFICIARY_NOT_FOUND`. Un compte bloqué est crédité normalement, pour ne pas révéler le blocage. Un compte du client lui-même doit être actif, même désigné par son IBAN.
- **Bases locales existantes** : les comptes ouverts avec l'ancien bouchon sont absents du ledger, et `GET /accounts` répond 500. Recréer la base.
- L'audit d'une écriture ne contient ni `description` ni `metadata`, qui peuvent porter des données personnelles.

## 8. Exigences non fonctionnelles
- Test de concurrence AC-7 obligatoire dans la CI.
- Toute écriture ledger est auditée.

## 9. UI
Parcours en 3 étapes : saisie → récapitulatif → résultat. Afficher clairement les erreurs métier.

- `/transfers/new` : saisie et récapitulatif. `/transfers/:id` : résultat, et retour après l'OTP. Le client confirme lui-même, rien n'est exécuté au retour.
- La clé d'idempotence vit avec la page `/transfers/new`. Si la réponse n'arrive pas, le client peut réessayer sur cette page. S'il la quitte, il doit vérifier ses comptes : la page le lui dit.

## 10. Hors périmètre
Virements externes SEPA, virements programmés et récurrents, virement groupé (SPEC suivante), bénéficiaires enregistrés.

## 11. Notes pour l'implémentation
- Lis : *Accounting for Developers* (Modern Treasury), et le chapitre « Transactions » de *Designing Data-Intensive Applications*.
- Choix du verrouillage et mesures : [ADR-0012](../adr/0012-pessimistic-ledger-locking.md).
