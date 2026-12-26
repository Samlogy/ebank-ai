# Synthèse — SPEC-005, PR 3/3 : données de démonstration

| | |
|---|---|
| PR | [#17](https://github.com/Samlogy/ebank-ai/pull/17), vers `develop` |
| Spec | [SPEC-005](../specs/SPEC-005-transaction-history.md), terminée avec cette PR |
| Tests | 355 tests backend au vert, et un essai dans Chromium avec un Keycloak neuf |

## 1. En bref

Avec le profil `dev`, un backend lancé sur une base vide crée Alice et Bob avec 12 mois d'opérations : salaire, loyer, courses, abonnements, épargne et virements entre eux. L'application est utilisable dès la première connexion. Les 9 critères de SPEC-005 sont couverts.

```bash
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

**À faire sur une base existante :** repartir de zéro, car les identifiants d'Alice et Bob dans Keycloak ont changé. La commande est dans le [README](../../README.md#10-démarrage-rapide) ; elle efface toutes les données locales.

## 2. Ce qui a été livré

| Élément | Contenu |
|---|---|
| Générateur | Environ 1 500 écritures : 12 salaires et 12 loyers par client, une soixantaine de paiements par carte par mois, 40 commerçants, 3 pockets |
| Ledger | Date passée possible sur une écriture ; une date future est refusée |
| Keycloak | Identifiants fixes pour `alice` et `bob` |
| Audit | Chaque écriture garde aussi le moment réel de son enregistrement |
| CI | Une modification du realm Keycloak lance les tests backend |

## 3. Comment ça marche

```mermaid
flowchart LR
    G[Générateur, profil dev] -- 1. clients --> C[customers]
    G -- 2. compte et pockets --> A[accounts]
    G -- "3. écritures datées, LedgerCommands" --> L[ledger]
    L -- LedgerEntryPosted --> T[Historique]
    L -- LedgerEntryPosted --> U[Audit]
```

Tout est créé dans une seule transaction : en cas d'échec, la base reste vide et le démarrage suivant recommence.

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Hasard | Une graine par client et par mois | Une seule graine | Juin 2026 contient toujours les mêmes opérations, quel que soit le jour de création |
| Identité | Identifiants fixes dans le realm | Création à la première connexion | L'historique existe dès le démarrage |
| Date passée | Champ optionnel de l'écriture | Insertion directe en base | Le ledger reste le seul à écrire, avec ses contrôles |
| Libellés | Bruts, ex. `CB CARREFOUR CITY 1234 PARIS 15` | Nom propre du commerçant | C'est ce que la catégorisation (SPEC-015) devra comprendre |
| Emplacement | Module `transactions` | Nouveau module | Pas de changement de la structure du projet |

## 5. Zone réservée modifiée

Le changement dans `ledger/domain` et `ledger/application` se limite à cette date optionnelle : une surcharge de `JournalEntry.of`, le refus d'une date future et une ligne dans `LedgerService`. Une annulation garde toujours la date du jour. **À relire en priorité.**

## 6. Problèmes trouvés en relecture

Aucun point bloquant. Corrigé ensuite :

- **Trace d'audit :** une écriture antidatée ressemblait à une vraie opération ancienne.
- **Annulation après un échec :** elle n'était pas testée.
- **Mois de référence :** rien ne signalait un changement des données dont dépendront les evals.
- **Date de fin dans le futur :** le démarrage échouait avec un message obscur.
- **Interfaces internes :** celles qui créent un client ou un compte sont maintenant réservées au générateur par un test d'architecture. Un outil IA ne pourra pas s'en servir.

## 7. Vérification dans un navigateur

Backend en profil `dev`, avec PostgreSQL, Redis et Keycloak neufs :

| Vérification | Résultat |
|---|---|
| Création au démarrage | 1 541 écritures en 20 secondes, une seule fois par base |
| Connexion d'Alice, puis de Bob | Chacun retrouve son compte, son solde, ses pockets et ses 12 salaires |
| Virement de 25 € d'Alice à Bob | En tête de l'historique |
| Ledger | Équilibré, et chaque mouvement est dans l'historique |
| Journaux | Aucune erreur, aucun nom, email ni IBAN |

## 8. Dette restante de SPEC-005

| Point | Quand |
|---|---|
| Chaque partie d'un virement voit le nom complet de l'autre : payer 0,01 € suffit pour savoir à qui est un IBAN | À décider |
| Le ledger ne garde pas le commerçant : si l'historique est perdu, il l'est aussi | À décider (zone 🧠) |
| `TransactionRecorded` ne donne pas la date de l'opération | Avant les statistiques (SPEC-018) et les notifications |
| Les identifiants des comptes et des opérations changent à chaque création : les evals ne doivent pas les citer | SPEC-012 |
| L'audit attribue l'ouverture des comptes de démo à Alice et Bob, pas au système | À décider |
| Un lien ouvert sans être connecté perd ses filtres | À décider |

## 9. Par où commencer la lecture du code

1. [`JournalEntry`](../../backend/src/main/java/com/novabank/ledger/domain/JournalEntry.java) : la date optionnelle.
2. [`DemoDataSeeder`](../../backend/src/main/java/com/novabank/transactions/application/demo/DemoDataSeeder.java) : la création, dans une seule transaction.
3. [`DemoHistory`](../../backend/src/main/java/com/novabank/transactions/application/demo/DemoHistory.java) : l'invention des 12 mois.
4. [`DemoHistoryTest`](../../backend/src/test/java/com/novabank/transactions/application/demo/DemoHistoryTest.java) : ce qui est garanti, dont un solde jamais négatif.
