# Synthèse — SPEC-005, PR 1/3 : historique des transactions (API)

| | |
|---|---|
| PR | [#15](https://github.com/Samlogy/ebank-ai/pull/15), mergée (squash) dans `develop` le 26/12/2026 |
| Spec | [SPEC-005](../specs/SPEC-005-transaction-history.md), il reste les pages web (PR 2) et les données de démo (PR 3) |

## 1. En bref

Chaque écriture du ledger devient une ligne lisible dans l'historique des clients concernés : libellé, contrepartie, sens, montant. Le client peut filtrer, chercher un texte, parcourir page par page et exporter en CSV.

Il n'y a pas encore d'écran, ni de données de démonstration.

## 2. Ce qui a été livré

| Élément | Contenu |
|---|---|
| `GET /transactions` | Neuf filtres cumulables, pagination par curseur |
| `GET /transactions/{id}` | Détail |
| `GET /transactions/export.csv` | Export pour Excel en français, 10 000 lignes au maximum, audité |
| `POST /admin/transactions/rebuild` | Reconstruction depuis le ledger, rôle ADMIN, auditée |
| `TransactionRecorded` | Événement pour la catégorisation, les notifications et les statistiques |

## 3. Comment ça marche

```mermaid
flowchart LR
    L[Ledger] -- LedgerEntryPosted --> P[Projection]
    A[Comptes et clients] -- titulaire, IBAN masqué --> P
    P --> T[(transaction_view)]
    P -- TransactionRecorded --> F[IA, notifications, statistiques]
    T --> S[Liste, détail, export]
    L -. rebuild .-> P
```

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Identifiant d'une ligne | Calculé depuis l'écriture et le compte | Aléatoire | Un lien reste valable après une reconstruction |
| Reconstruction | Compléter et corriger les lignes | Vider puis recréer | Le ledger ne connaît ni les commerçants ni les catégories |
| Export | Lecture par pages de 1 000 lignes | Une seule longue requête | Un client lent ne bloque pas une connexion à la base |
| Libellés dans le CSV | Formules neutralisées | Texte brut | Un autre client pourrait envoyer un libellé piégé |
| Jours des filtres | Heure de Paris | UTC | Un achat à 0 h 30 doit apparaître le bon jour |
| Numéros de compte | Tirés au hasard | À la suite | L'IBAN masqué est maintenant montré à l'autre partie d'un virement : avec des numéros qui se suivent, ses 4 derniers caractères suffisaient à retrouver l'IBAN complet |
| Relecture du ledger | `ledger/infrastructure` | `ledger/application` | La seconde est une zone réservée au développeur |

## 5. Vérifications

- **Tests :** 335 tests backend au vert.
- **Relecture :** aucun point bloquant. Corrigé ensuite :
  - la reconstruction pouvait remplacer un nom d'origine par un nom plus récent ;
  - un nom de plus de 255 caractères bloquait l'historique des deux clients ;
  - un virement avec frais affichait « Plusieurs comptes » au lieu du bénéficiaire ;
  - un téléchargement annulé remplissait les journaux d'erreurs ;
  - deux tests ne prouvaient pas ce qu'ils annonçaient (nom de la contrepartie, envoi au fil de l'eau).
- **Vitesse :** sur 100 000 lignes d'un même client, chaque recherche testée répond en moins de 150 ms. Une première version mettait 178 ms pour une recherche de texte ; le texte est maintenant stocké en minuscules.

## 6. Écarts et dette

| Point | Quand |
|---|---|
| Un virement montre à chacun le nom complet de l'autre : payer 0,01 € suffit pour connaître le titulaire d'un IBAN | À décider |
| Le ledger ne garde pas le commerçant : si la table est perdue, il l'est aussi | À décider (zone 🧠) |
| Le remboursement d'un paiement par carte affiche « NovaBank », pas le commerçant | SPEC-007 |
| Les comptes ouverts avant cette PR gardent leur ancien numéro, devinable | Recréer la base locale |
| Un mot tapé sans ses accents n'est pas trouvé | À décider |
| L'export coupé à 10 000 lignes ne le signale pas dans le fichier | PR 2, dans la page |

## 7. Critères d'acceptation

| Critère | État |
|---|---|
| AC-1 à AC-6, AC-8 | ✅ Faits |
| AC-7 données de démo | ⬜ PR 3 : antidater une écriture demande de modifier `ledger/domain`, zone réservée |
| AC-9 page web | ⬜ PR 2 |

## 8. Par où commencer la lecture du code

1. [`TransactionProjection`](../../backend/src/main/java/com/novabank/transactions/application/TransactionProjection.java) : d'une écriture aux lignes des clients.
2. [`JdbcTransactionRepository`](../../backend/src/main/java/com/novabank/transactions/infrastructure/JdbcTransactionRepository.java) : les filtres et la mise à jour d'une ligne.
3. [`TransactionService`](../../backend/src/main/java/com/novabank/transactions/application/TransactionService.java) : la pagination et l'export.
4. [`TransactionsIntegrationTest`](../../backend/src/test/java/com/novabank/transactions/TransactionsIntegrationTest.java) : le comportement attendu, critère par critère.
