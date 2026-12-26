# SPEC-005 — Historique des transactions (projection, filtres, export, données de démo)

| Champ | Valeur |
|---|---|
| Statut | In Review |
| Module(s) | `transactions` (nouveau module de lecture), `ledger` (publication d'événement) |
| Phase / semaine | Phase 1 / S3 |
| Implémenté par | Claude |
| Dépend de | SPEC-004 |
| ADR liés | 0002 |

## 1. Contexte et objectif
Le ledger est optimisé pour l'exactitude, pas pour l'affichage. Le module `transactions` construit une **projection de lecture**
(CQRS) : une ligne par mouvement visible par le client, enrichie (contrepartie, libellé, catégorie, sens).
Un **générateur de données** (profil `dev`) crée 12 mois d'historique réaliste, indispensable pour l'IA et les analytics.

## 2. User stories
- En tant que **client**, je veux voir l'historique de mes mouvements, filtrer par période, montant, sens, catégorie ou texte.
- En tant que **client**, je veux exporter mes transactions en CSV.
- En tant que **développeur**, je veux un historique réaliste en une commande.

## 3. Critères d'acceptation
- [x] **AC-1** — Given une écriture ledger passée, When l'événement `LedgerEntryPosted` est consommé, Then une ligne `transaction_view` est créée **par compte client concerné** (un virement entre deux clients = une ligne débit chez l'un, une ligne crédit chez l'autre). Rejouer l'événement ne crée pas de doublon.
- [x] **AC-2** — Given un client, When `GET /api/v1/transactions?accountId=…`, Then seules ses transactions sont renvoyées, triées par date décroissante, en **pagination par curseur** (`cursor`, `limit` ≤ 100).
- [x] **AC-3** — Given les filtres `from`, `to`, `direction` (IN/OUT), `minAmount`, `maxAmount`, `category`, `q` (texte sur libellé et contrepartie), When ils sont combinés, Then le résultat respecte tous les filtres (un seul endpoint).
- [x] **AC-4** — Given `from > to` ou une période > 24 mois, Then `400`.
- [x] **AC-5** — Given une transaction d'un autre client, When `GET /api/v1/transactions/{id}`, Then `404`.
- [x] **AC-6** — Given des filtres, When `GET /api/v1/transactions/export.csv`, Then un CSV (séparateur `;`, UTF-8 avec BOM, montants au format `1234,56`) est **streamé** (pas chargé en mémoire), max 10 000 lignes.
- [x] **AC-7** — Given le profil `dev` et une base vide, When le backend démarre avec `ebank.seed.enabled=true`, Then `alice` et `bob` ont 12 mois d'historique : salaire mensuel, loyer, ~60 paiements carte/mois chez ~40 commerçants réalistes, quelques virements entre eux et vers leurs pockets. Toutes les écritures passent par `LedgerCommands` (jamais d'insert direct).
- [x] **AC-8** — Given 100 000 lignes en base, When une recherche filtrée paginée est faite, Then elle répond en < 150 ms (index vérifiés avec `EXPLAIN`).
- [x] **AC-9** — Web : page `/transactions` avec filtres (synchronisés dans l'URL), liste groupée par jour, défilement infini, détail en panneau latéral, bouton export.

## 4. Contrat API
```yaml
paths:
  /api/v1/transactions:
    get:
      parameters:
        - { name: accountId, in: query, schema: { type: string, format: uuid } }
        - { name: from, in: query, schema: { type: string, format: date } }
        - { name: to, in: query, schema: { type: string, format: date } }
        - { name: direction, in: query, schema: { enum: [IN, OUT] } }
        - { name: minAmount, in: query, schema: { type: string } }
        - { name: maxAmount, in: query, schema: { type: string } }
        - { name: category, in: query, schema: { type: string } }
        - { name: q, in: query, schema: { type: string, maxLength: 100 } }
        - { name: cursor, in: query, schema: { type: string } }
        - { name: limit, in: query, schema: { type: integer, default: 30, maximum: 100 } }
      responses:
        "200":
          content:
            application/json:
              schema:
                properties:
                  items: { type: array, items: { $ref: "#/components/schemas/Transaction" } }
                  nextCursor: { type: string, nullable: true }
        "400": { description: "VALIDATION_ERROR, INVALID_PERIOD, INVALID_AMOUNT_RANGE ou INVALID_CURSOR" }
  /api/v1/transactions/{transactionId}:
    get: { summary: Détail, responses: { "404": { description: TRANSACTION_NOT_FOUND } } }
  /api/v1/transactions/export.csv:
    get: { summary: Export CSV (mêmes filtres) }
  /api/v1/admin/transactions/rebuild:
    post: { summary: Reconstruire depuis le ledger (rôle ADMIN), renvoie le nombre d'écritures relues }
components:
  schemas:
    Transaction:
      properties:
        id:               { type: string, format: uuid }
        accountId:        { type: string, format: uuid }
        pocketId:         { type: string, format: uuid, nullable: true }
        direction:        { enum: [IN, OUT] }
        amount:           { $ref: "#/components/schemas/Money" }
        label:            { type: string }
        counterpartyName: { type: string }
        counterpartyIbanMasked: { type: string, nullable: true }
        type:             { enum: [TRANSFER, POCKET_MOVE, CARD_PAYMENT, SALARY, FEE, OTHER] }
        category:         { type: string, nullable: true, description: "rempli par SPEC-015" }
        merchant:         { type: string, nullable: true }
        bookedAt:         { type: string, format: date-time }
        reference:        { properties: { type: { type: string }, id: { type: string } } }
```

## 5. Modèle de données
Schéma `transactions`, table `transaction_view` :
`id UUID PK`, `customer_id`, `account_id`, `pocket_id`, `ledger_entry_id`, `ledger_account_id`, `direction`, `amount NUMERIC(19,4)` (positif),
`currency`, `label`, `counterparty_name`, `counterparty_iban_masked`, `type`, `category`, `category_source [RULE|AI|USER]`, `merchant`,
`booked_at`, `reference_type`, `reference_id`, `search_vector TSVECTOR` (french, généré), `search_text TEXT` (minuscules, généré).
Contraintes / index : `UNIQUE(ledger_entry_id, ledger_account_id)` (idempotence), `(customer_id, account_id, booked_at DESC, id DESC)`, `(customer_id, booked_at DESC, id DESC)` pour la liste sans compte, GIN sur `search_vector`, GIN trigramme sur `search_text`, `(customer_id, category, booked_at)`.

## 6. Événements
| Événement | Publié par | Payload | Consommateurs |
|---|---|---|---|
| `LedgerEntryPosted` (**à ajouter dans le module ledger, SPEC-004**) | `ledger` | `entryId`, `type`, `referenceType/Id`, `description`, `postings[{ledgerAccountId, amount, currency}]`, `occurredAt` | `transactions` |
| `TransactionRecorded` | `transactions` | `transactionId`, `customerId`, `label`, `counterpartyName`, `type`, `amount`, `direction` | `ai` (catégorisation SPEC-015), `analytics`, `notifications` |

## 7. Règles métier et cas limites
- La contrepartie est résolue via `accounts.api` (propriétaire du compte ledger opposé) ou via les métadonnées de l'écriture (commerçant pour un paiement carte). Si un ledger account n'appartient à aucun client (compte interne de la banque), pas de ligne.
- Curseur : encodage Base64 opaque de `(booked_at, id)` — pas d'offset.
- Le générateur de seed crée les comptes ledger internes `BANK_MERCHANT_SETTLEMENT` et `BANK_PAYROLL` (contreparties).
- **Base vide** : aucun client. Sinon le générateur ne fait rien. Tout est créé dans une seule transaction.
- **Identité** : `alice` et `bob` ont un identifiant fixe dans le realm Keycloak. Le générateur crée leur profil avant leur première connexion.
- **Écriture antidatée** : `NewJournalEntry.occurredAt`, vide pour maintenant, jamais dans le futur. Réservée à la reprise d'un historique. Une annulation a toujours la date du jour. L'audit garde aussi le moment réel de l'enregistrement (`recordedAt`).
- La recherche `q` utilise `plainto_tsquery('french', q)` + `pg_trgm` pour les noms de commerçants. Elle trouve les mots accordés et les morceaux de mots, mais pas un mot tapé sans ses accents.
- **Dates** : `from` et `to` sont des jours à Paris, `to` inclus. Sans `to`, la période de 24 mois se compte jusqu'à aujourd'hui.
- **Contrepartie** : pour un autre client, prénom et nom du titulaire et IBAN masqué, jamais le libellé de son compte. Pour ses propres comptes, leur libellé. Sans nom connu : « Client NovaBank », jamais l'identifiant de connexion. Plusieurs clients en face : « Plusieurs comptes ». Pour un compte interne sans métadonnée : `NovaBank`. Les noms sont ceux du jour de l'opération.
- **Métadonnées d'une écriture** : `merchant` (paiement carte) et `counterparty` (autre contrepartie extérieure, ex. un employeur).
- **Extourne** : une nouvelle ligne de type `OTHER`, « Annulation : … ». La ligne d'origine reste.
- **Mouvement de pocket** : deux lignes pour le même client, une par côté.
- **`TransactionRecorded`** peut être publié deux fois pour le même `transactionId`. L'identifiant ne change jamais, même après une reconstruction.
- **Export** : les 10 000 lignes les plus récentes. Un libellé qui commence par `=`, `+`, `-` ou `@` est précédé d'une apostrophe : il peut venir d'un autre client, et un tableur l'exécuterait.

## 8. Exigences non fonctionnelles
- Projection idempotente et rejouable : commande d'administration `POST /api/v1/admin/transactions/rebuild` (rôle ADMIN) qui reconstruit depuis le ledger. Elle ne supprime rien, ne publie pas `TransactionRecorded`, et ne touche ni aux contreparties, ni aux commerçants, ni aux catégories déjà connus : le ledger ne les conserve pas. Elle est auditée (`TransactionsRebuilt`).
- L'export CSV est audité (`TransactionsExported`).

## 9. UI
Filtres en chips, montants verts (IN) / neutres (OUT), icône par type, états vide et erreur.

- **Adresse** : les filtres portent les mêmes noms que dans l'API. L'opération ouverte est dans `?transaction=<id>` : un lien, un rechargement et « Précédent » retrouvent la même vue.
- **Filtres** : appliqués par le bouton « Filtrer », pas à chaque frappe. Le filtre `category` est lu dans l'adresse, mais son champ viendra avec SPEC-015.
- **Jours** : regroupés à l'heure de Paris, comme les filtres.
- **Défilement** : un bouton « Afficher la suite » charge aussi la page suivante, pour le clavier et les lecteurs d'écran.
- **Export** : la page indique la limite de 10 000 lignes.

## 10. Hors périmètre
Catégorisation (SPEC-015), relevés PDF (phase 3), recherche sémantique.

## 11. Notes pour l'implémentation
- Ajouter `transactions` à la liste des modules de `CLAUDE.md` §3 (déjà fait dans le kit).
- La seed doit être **déterministe** (graine `Random` fixe) pour que les evals soient reproductibles : un mois donné contient toujours les mêmes opérations. Fixer aussi `ebank.seed.until` (ex. `2026-12-20T12:00:00Z`) pour obtenir exactement la même période. Les identifiants (comptes, opérations) et les IBAN changent à chaque création : ne pas les citer dans les evals.
