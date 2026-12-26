# SPEC-003 — Comptes et pockets

| Champ | Valeur |
|---|---|
| Statut | Done |
| Module(s) | `accounts` (+ interface `ledger.api.LedgerQueries` en lecture) |
| Phase / semaine | Phase 1 / S1–S2 |
| Implémenté par | Claude (l'implémentation réelle du ledger est 🧠 humaine, SPEC-004) |
| Dépend de | SPEC-002 |
| ADR liés | 0002 |

## 1. Contexte et objectif
Un client possède un ou plusieurs **comptes** (courant, épargne). Un compte peut contenir des **pockets** :
des sous-comptes pour mettre de l'argent de côté (« Vacances », « Impôts »).
Chaque compte et chaque pocket correspond à un **compte du ledger** : le solde n'est **jamais stocké ici**,
il est demandé au module `ledger`.

## 2. User stories
- En tant que **client**, je veux voir tous mes comptes avec leur solde.
- En tant que **client**, je veux voir le détail d'un compte (IBAN, BIC, RIB, solde, pockets).
- En tant que **client**, je veux renommer un compte ou une pocket.
- En tant que **client**, je veux créer et clôturer des pockets.
- En tant que **nouveau client**, je veux qu'un compte courant soit ouvert automatiquement.

## 3. Critères d'acceptation
- [x] **AC-1** — Given l'événement `CustomerRegistered`, When il est consommé, Then un compte `CHECKING` en `EUR` est ouvert avec un IBAN français **valide (clé mod 97)**, et `AccountOpened` est publié.
- [x] **AC-2** — Given un client, When `POST /api/v1/accounts` `{ type: SAVINGS }`, Then un compte épargne est ouvert (max 1 `CHECKING` + 3 `SAVINGS` par client, sinon `409 ACCOUNT_LIMIT_REACHED`).
- [x] **AC-3** — Given un client, When `GET /api/v1/accounts`, Then il reçoit uniquement **ses** comptes, chacun avec `availableBalance` = solde ledger du compte principal + somme des pockets (`totalBalance`) et `mainBalance`.
- [x] **AC-4** — Given le compte d'un autre client, When `GET /api/v1/accounts/{id}`, Then `404` (et non `403`, pour ne pas révéler l'existence).
- [x] **AC-5** — Given un compte, When `GET /api/v1/accounts/{id}`, Then la réponse contient IBAN masqué par défaut, BIC, pockets ; `GET /api/v1/accounts/{id}/rib` renvoie le RIB complet (IBAN en clair, titulaire, BIC, banque) et publie `RibViewed` (audit).
- [x] **AC-6** — Given un compte `ACTIVE`, When `POST /api/v1/accounts/{id}/pockets` `{ name, goalAmount? }`, Then une pocket est créée (max 10 par compte, nom unique dans le compte).
- [x] **AC-7** — Given une pocket avec un solde > 0, When `POST …/pockets/{pocketId}/close`, Then `409 POCKET_NOT_EMPTY`.
- [x] **AC-8** — Given une pocket vide, When on la clôture, Then statut `CLOSED` (jamais supprimée), elle n'apparaît plus dans la liste par défaut.
- [x] **AC-9** — Given `PATCH /api/v1/accounts/{id}` `{ label }`, Then seul le libellé change ; IBAN, type et devise sont immuables.
- [x] **AC-10** — Web : page `/accounts` (liste avec soldes), page `/accounts/:id` (détail, pockets, bouton « Copier le RIB », création/clôture de pocket).

## 4. Contrat API
```yaml
paths:
  /api/v1/accounts:
    get:  { summary: Mes comptes }
    post: { summary: Ouvrir un compte, requestBody: { content: { application/json: { schema: { properties: { type: { enum: [SAVINGS] } } } } } } }
  /api/v1/accounts/{accountId}:
    get:   { summary: Détail du compte }
    patch: { summary: Renommer (label uniquement) }
  /api/v1/accounts/{accountId}/rib:
    get:
      summary: RIB complet (audité)
      responses:
        "200": { content: { application/json: { schema: { $ref: "#/components/schemas/Rib" } } } }
  /api/v1/accounts/{accountId}/pockets:
    post: { summary: Créer une pocket }
  /api/v1/accounts/{accountId}/pockets/{pocketId}:
    patch: { summary: Renommer / changer l'objectif }
  /api/v1/accounts/{accountId}/pockets/{pocketId}/close:
    post: { summary: Clôturer une pocket vide }
components:
  schemas:
    Account:
      properties:
        id:               { type: string, format: uuid }
        type:             { enum: [CHECKING, SAVINGS] }
        label:            { type: string }
        ibanMasked:       { type: string, example: "FR76 **** **** **** **** ***1 234" }
        bic:              { type: string }
        currency:         { type: string, example: EUR }
        status:           { enum: [ACTIVE, FROZEN, CLOSED] }
        mainBalance:      { $ref: "#/components/schemas/Money" }
        totalBalance:     { $ref: "#/components/schemas/Money" }
        pockets:          { type: array, items: { $ref: "#/components/schemas/Pocket" } }
    Rib:
      properties:
        holder:   { type: string }
        iban:     { type: string, example: "FR7630006000011234567890189" }
        bic:      { type: string }
        bankName: { type: string }
    Pocket:
      properties:
        id:         { type: string, format: uuid }
        name:       { type: string, maxLength: 40 }
        balance:    { $ref: "#/components/schemas/Money" }
        goalAmount: { $ref: "#/components/schemas/Money" }
        status:     { enum: [ACTIVE, CLOSED] }
    Money:
      properties:
        amount:   { type: string, example: "1250.00", description: "chaîne pour éviter les erreurs de flottants côté JS" }
        currency: { type: string }
```

## 5. Modèle de données
Schéma `accounts` :
- `account(id, customer_id, type, label, iban UNIQUE, bic, currency, status, ledger_account_id UNIQUE, opened_at, version)`
- `pocket(id, account_id FK, name, goal_amount, goal_currency, status, ledger_account_id UNIQUE, created_at, version)` + `UNIQUE(account_id, name) WHERE status='ACTIVE'`

## 6. Événements
| Événement | Publié quand | Consommateurs |
|---|---|---|
| `AccountOpened` | ouverture | `audit` |
| `PocketCreated` / `PocketClosed` | | `audit` |
| `RibViewed` | consultation RIB complet | `audit` |

## 7. Règles métier et cas limites
- **IBAN** : format FR (`FR` + 2 chiffres de clé + code banque 5 + guichet 5 + compte 11 + clé RIB 2). Tirer un numéro de compte au hasard (jamais séquentiel, voir plus bas), calculer la clé RIB **et** la clé IBAN (ISO 7064 mod 97-10). Tests avec IBAN connus.
- BIC fictif fixe : `NOVAFRPPXXX`.
- **Interface temporaire avec le ledger** : définir `ledger.api.LedgerQueries` (`Money balanceOf(UUID ledgerAccountId)`, `Map<UUID, Money> balancesOf(Set<UUID>)`) et une implémentation **bouchon** qui renvoie 0 — elle sera remplacée par l'implémentation humaine en SPEC-004. Ajouter `ledger.api.LedgerCommands.openLedgerAccount(...)` de la même façon.
- **Sens de dépendance** : `accounts` appelle `ledger.api`, jamais l'inverse (pas de cycle, CLAUDE.md §3). Le compte ledger est ouvert par `openLedgerAccount(ownerType, ownerId, currency)` dans la même transaction que le compte ou la pocket.
- Le compte courant n'est ouvert qu'à l'inscription : `POST /accounts` n'accepte que `SAVINGS`.
- Libellé : 60 caractères au maximum. Un champ non modifiable dans un `PATCH` est refusé (`400 FIELD_NOT_EDITABLE`).
- **Pockets** : nom unique et limite de 10 parmi les pockets `ACTIVE` (le nom d'une pocket clôturée redevient libre). Objectif strictement positif, 2 décimales au maximum, en EUR ; il peut être changé, pas retiré. Clôturer deux fois est sans effet.
- Le nom est comparé à l'identique : « Vacances » et « vacances » peuvent coexister.
- Un compte `FROZEN` refuse les nouvelles pockets ; renommer et clôturer restent possibles.
- `goalAmount` en entrée utilise le schéma `MoneyInput` : mêmes champs que `Money`, avec les règles de validation ci-dessus.
- Codes d'erreur : `POCKET_NAME_TAKEN`, `POCKET_LIMIT_REACHED`, `POCKET_NOT_EMPTY`, `POCKET_CLOSED` (`409`), `ACCOUNT_NOT_ACTIVE` (`422`, comme SPEC-004), `ACCOUNT_NOT_FOUND`, `POCKET_NOT_FOUND` (`404`).
- **À traiter en SPEC-004** : un crédit arrivant pendant la clôture d'une pocket. Le solde est lu puis la pocket clôturée, sans verrou du ledger.
- **IBAN masqué** : avec des numéros de compte qui se suivent, ses 4 derniers caractères suffisaient à retrouver l'IBAN complet. Les numéros sont tirés au hasard depuis SPEC-005, qui montre l'IBAN masqué à l'autre partie d'un virement. Un compte ouvert avant garde son numéro : recréer la base locale.
- Le bouchon n'enregistre rien : les comptes ouverts avant SPEC-004 n'auront pas de compte dans le vrai ledger. Recréer la base locale à ce moment-là.
- Le compte courant s'ouvre en asynchrone : le premier `GET /accounts` d'un nouveau client peut être vide.
- `GET /accounts` : un seul appel groupé `balancesOf` (pas de N+1).

## 8. Exigences non fonctionnelles
- Propriété : toute requête vérifie `account.customerId == currentCustomer.id`.
- IBAN complet jamais loggé.

## 9. UI
Liste en cartes (type, libellé, solde total), détail avec pockets en barres de progression vers l'objectif.
Montants formatés avec `Intl.NumberFormat('fr-FR', { style: 'currency' })`, jamais de calcul en `number` côté front.

## 10. Hors périmètre
Mouvements d'argent entre pockets (SPEC-004), clôture de compte, comptes joints, multi-devises.

## 11. Notes pour l'implémentation
Le calcul IBAN est un excellent sujet de tests paramétrés (`@ParameterizedTest` + `@CsvSource`).
