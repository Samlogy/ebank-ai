# SPEC-007 — Cartes simulées

| Champ | Valeur |
|---|---|
| Statut | Ready |
| Module(s) | `cards` (+ `ledger.api` pour les paiements) |
| Phase / semaine | Phase 1 / S3 |
| Implémenté par | Claude |
| Dépend de | SPEC-004, SPEC-005 |
| ADR liés | — |

## 1. Contexte et objectif
Gérer des cartes **simulées** (aucun vrai réseau, aucun vrai numéro). Le client pilote sa carte (geler, plafonds, options).
Un **simulateur d'autorisation** (dev/admin) produit des paiements carte réalistes qui passent par le ledger.

## 2. User stories
- En tant que **client**, je veux voir mes cartes, en commander une, la geler temporairement, la faire opposer en cas de perte.
- En tant que **client**, je veux régler mes plafonds et autoriser/interdire le paiement en ligne, à l'étranger, sans contact.

## 3. Critères d'acceptation
- [ ] **AC-1** — Given un compte courant actif, When `POST /api/v1/cards { accountId, type: VIRTUAL }`, Then carte `ACTIVE` immédiatement ; `PHYSICAL` → `ORDERED` (max 1 physique + 3 virtuelles actives par compte, sinon `409 CARD_LIMIT_REACHED`). Commander une carte exige le step-up MFA.
- [ ] **AC-2** — Given une carte `ORDERED`, When `POST …/activate { last4 }` avec les bons 4 derniers chiffres, Then `ACTIVE` ; 3 échecs → `BLOCKED`.
- [ ] **AC-3** — Given une carte, When `GET /api/v1/cards/{id}`, Then on obtient `maskedPan` (`**** **** **** 4821`), expiration, statut, plafonds, options — **jamais** de PAN complet ni de CVV (ils n'existent pas en base).
- [ ] **AC-4** — Given une carte `ACTIVE`, When `POST …/freeze` puis `…/unfreeze`, Then statut `FROZEN` puis `ACTIVE` ; événements publiés.
- [ ] **AC-5** — Given `POST …/block { reason: LOST|STOLEN|DAMAGED }`, Then statut `BLOCKED` **irréversible** ; la réponse propose `replacementAvailable: true`.
- [ ] **AC-6** — Given `PATCH …/settings`, Then plafonds (`monthlyPaymentLimit` ≤ 5 000 €, `dailyWithdrawalLimit` ≤ 1 000 €) et options (`online`, `abroad`, `contactless`) sont mis à jour ; augmenter un plafond exige le step-up MFA, le baisser non.
- [ ] **AC-7** — Given le simulateur `POST /api/v1/sim/card-authorizations` (rôle ADMIN, profil `dev`), When une autorisation arrive (`cardToken, amount, merchantName, mcc, country, channel[ONLINE|IN_STORE|CONTACTLESS]`), Then elle est **refusée** avec un code précis si : carte non `ACTIVE` (`CARD_INACTIVE`), option désactivée (`ONLINE_DISABLED`, `ABROAD_DISABLED`), plafond mensuel dépassé (`LIMIT_EXCEEDED`), solde insuffisant (`INSUFFICIENT_FUNDS`) ; sinon **acceptée** → écriture ledger (débit compte client, crédit `BANK_MERCHANT_SETTLEMENT`) avec métadonnées commerçant.
- [ ] **AC-8** — Given une autorisation acceptée, Then `transactions` affiche une ligne `CARD_PAYMENT` avec le commerçant (via `LedgerEntryPosted`).
- [ ] **AC-9** — Web : page `/cards` (visuel de carte, toggles, curseurs de plafonds, consommation du mois), parcours « Perte / vol » avec confirmation explicite.

## 4. Contrat API
```yaml
paths:
  /api/v1/cards:                     { get: { summary: Mes cartes }, post: { summary: Commander } }
  /api/v1/cards/{cardId}:            { get: { summary: Détail } }
  /api/v1/cards/{cardId}/activate:   { post: {} }
  /api/v1/cards/{cardId}/freeze:     { post: {} }
  /api/v1/cards/{cardId}/unfreeze:   { post: {} }
  /api/v1/cards/{cardId}/block:      { post: {} }
  /api/v1/cards/{cardId}/settings:   { patch: {} }
  /api/v1/sim/card-authorizations:   { post: { summary: "Simulateur (dev, ADMIN)" } }
components:
  schemas:
    Card:
      properties:
        id:        { type: string, format: uuid }
        accountId: { type: string, format: uuid }
        type:      { enum: [VIRTUAL, PHYSICAL] }
        maskedPan: { type: string }
        expiry:    { type: string, example: "12/29" }
        status:    { enum: [ORDERED, ACTIVE, FROZEN, BLOCKED, EXPIRED] }
        settings:
          properties:
            monthlyPaymentLimit:  { $ref: "#/components/schemas/Money" }
            dailyWithdrawalLimit: { $ref: "#/components/schemas/Money" }
            online:      { type: boolean }
            abroad:      { type: boolean }
            contactless: { type: boolean }
        monthToDateSpent: { $ref: "#/components/schemas/Money" }
```

## 5. Modèle de données
Schéma `cards` : `card(id, customer_id, account_id, token UNIQUE, last4, expiry_month, expiry_year, type, status, block_reason, failed_activation_attempts, monthly_payment_limit, daily_withdrawal_limit, online, abroad, contactless, created_at, version)`,
`card_authorization(id, card_id, amount, currency, merchant_name, mcc, country, channel, decision, decline_code, journal_entry_id, created_at)`.

## 6. Événements
`CardOrdered`, `CardActivated`, `CardFrozen`, `CardUnfrozen`, `CardBlocked`, `CardSettingsChanged`, `CardAuthorizationDeclined` → `notifications`, `audit`.

## 7. Règles métier et cas limites
- Token : UUID aléatoire ; `last4` généré ; aucune donnée assimilable à un vrai PAN.
- Pays de la banque = `FR` ; `abroad` concerne tout autre pays.
- `monthToDateSpent` = somme des autorisations acceptées du mois calendaire.
- Une carte d'un compte `FROZEN`/`CLOSED` refuse tout.

## 8. Exigences non fonctionnelles
Le simulateur n'existe pas hors profil `dev` (bean conditionnel + test qui le vérifie).

## 9. UI
Visuel de carte stylisé (pas de logo réel de réseau), toggles avec effet immédiat et retour visuel.

## 10. Hors périmètre
Retraits DAB, remboursements commerçant, 3-D Secure, wallets mobiles.

## 11. Notes pour l'implémentation
Le seed de SPEC-005 peut basculer sur le simulateur une fois cette spec livrée (paiements plus réalistes).
