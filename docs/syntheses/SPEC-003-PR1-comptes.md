# Synthèse — SPEC-003, PR 1/3 : comptes, IBAN et RIB

| | |
|---|---|
| PR | [#8](https://github.com/Samlogy/ebank-ai/pull/8), mergée dans `develop` le 25/12/2026 |
| Spec | [SPEC-003](../specs/SPEC-003-accounts-pockets.md), toujours *In Progress* |
| ADR lié | [0002](../adr/0002-double-entry-ledger.md) (ledger en double entrée) |
| Taille | 41 fichiers, environ 1 250 lignes dont 390 de tests |
| Tests | 147 au vert, en local et en CI |

## 1. En bref

Chaque nouveau client reçoit automatiquement un compte courant avec un IBAN français valide. Il peut ouvrir jusqu'à trois comptes épargne, renommer ses comptes et consulter son RIB.

Les soldes valent tous 0 € pour l'instant : ils viennent d'un bouchon, que le ledger de SPEC-004 remplacera.

Il reste deux PR : les pockets, puis les pages web.

## 2. Ce qui a été livré

| Domaine | Contenu |
|---|---|
| `accounts` | Ouverture automatique, liste, détail, renommage, comptes épargne, RIB |
| `Iban` | Calcul des clés RIB et IBAN, validation, masquage |
| `ledger.api` | `LedgerQueries` (soldes) et `LedgerCommands` (ouverture), avec un bouchon à 0 € |
| `audit` | `AccountOpened` et `RibViewed` |
| `shared` | `MoneyDto` (montant en chaîne), `@Printable`, `FieldNotEditableException` |

## 3. Comment ça marche

```mermaid
sequenceDiagram
    participant C as customers
    participant A as accounts
    participant L as ledger (bouchon)
    participant DB as PostgreSQL
    participant J as audit
    C-->>A: CustomerRegistered (asynchrone)
    A->>DB: verrou sur les ouvertures de ce client
    A->>L: openLedgerAccount
    L-->>A: identifiant du compte ledger
    A->>DB: compte avec IBAN, dans la même transaction
    A-->>J: AccountOpened (asynchrone)
```

| Situation | Réponse |
|---|---|
| Compte inexistant ou d'un autre client | `404 ACCOUNT_NOT_FOUND`, sans distinction |
| Quatrième compte épargne | `409 ACCOUNT_LIMIT_REACHED` |
| Modification de l'IBAN, du type ou de la devise | `400 FIELD_NOT_EDITABLE` |

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Lien avec le ledger | `accounts` appelle `ledger.api` | `ledger` écoute `AccountOpened`, prévu par la spec | Les deux sens ensemble formaient un cycle, interdit par CLAUDE.md §3 |
| Bouchon | Dans `ledger/infrastructure` | `ledger/application` | Zone réservée au développeur |
| Limite de comptes | Verrou PostgreSQL par client | Compter sans verrou | Deux demandes simultanées dépasseraient la limite |
| Compte courant | Ouvert à l'inscription seulement | Permis par `POST /accounts` | Conforme au contrat de la spec |
| Compte d'autrui | `404` | `403` | Ne révèle pas que le compte existe |
| Clients déjà inscrits | Recréer la base locale | Rattrapage au démarrage | Pas de code à maintenir pour des données de test |

## 5. Problèmes trouvés en relecture

**Un IBAN masqué suffisait à retrouver l'IBAN complet.** Les numéros de compte se suivent. Les 4 derniers caractères contiennent la fin du numéro et la clé RIB, et ne correspondent qu'à un seul compte parmi les 9 700 premiers. (Corrigé en SPEC-005 : les numéros sont tirés au hasard.)

- *Corrigé :* l'IBAN masqué n'est plus écrit dans les journaux, et seul le titulaire le voit.
- *Reste à décider :* quoi afficher à un autre client, avant SPEC-005 et SPEC-006.

**Deux tests ne prouvaient pas ce qu'ils annonçaient.** L'un cherchait la trace d'audit au mauvais nom. L'autre donnait le même solde à tous les comptes, et n'aurait pas vu une inversion.

## 6. Écarts et dette

| Point | Quand |
|---|---|
| Affichage d'un IBAN à un autre client | Avant SPEC-005 |
| Comptes ouverts avec le bouchon, absents du vrai ledger | Recréer la base locale avec SPEC-004 |
| Ouverture en échec rejouée seulement au redémarrage | À planifier |
| Premier affichage d'un nouveau client parfois vide, car l'ouverture est asynchrone | PR 3 (web) |
| Temps de démarrage non remesuré, déjà proche de la limite de 15 s | PR 3 |

## 7. Critères d'acceptation

| Critère | État |
|---|---|
| AC-1 ouverture automatique, AC-2 comptes épargne, AC-4 compte d'autrui, AC-9 renommage | ✅ Faits |
| AC-3 soldes, AC-5 détail et RIB | 🟡 Faits, sauf les pockets (PR 2) |
| AC-6 à AC-8 pockets | ⬜ PR 2 |
| AC-10 pages web | ⬜ PR 3 |

## 8. Par où commencer la lecture du code

1. [`ledger/api`](../../backend/src/main/java/com/novabank/ledger/api) : les interfaces à implémenter en SPEC-004.
2. [`AccountService`](../../backend/src/main/java/com/novabank/accounts/application/AccountService.java) : ouverture, limites, RIB.
3. [`Iban`](../../backend/src/main/java/com/novabank/accounts/domain/Iban.java) et [`IbanTest`](../../backend/src/test/java/com/novabank/accounts/domain/IbanTest.java) : le calcul des clés.
4. [`AccountsIntegrationTest`](../../backend/src/test/java/com/novabank/accounts/AccountsIntegrationTest.java) : le comportement attendu, critère par critère.
