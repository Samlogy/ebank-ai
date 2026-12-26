# Synthèse — SPEC-003, PR 2/3 : pockets

| | |
|---|---|
| PR | [#9](https://github.com/Samlogy/ebank-ai/pull/9), mergée (squash) dans `develop` le 26/12/2026 |
| Spec | [SPEC-003](../specs/SPEC-003-accounts-pockets.md), il reste les pages web (PR 3) |
| Taille | 27 fichiers, environ 1 050 lignes ajoutées, dont 390 de tests et 100 pour la synthèse de la PR 1 |
| Tests | 168 au vert, en local et en CI |

## 1. En bref

Le client peut mettre de l'argent de côté dans des pockets : les créer, les renommer, leur fixer un objectif et les clôturer. Le solde total d'un compte additionne maintenant son solde principal et ses pockets.

Les soldes valent toujours 0 € : le vrai ledger arrive avec SPEC-004. Aucun mouvement d'argent entre pockets n'est possible d'ici là.

## 2. Ce qui a été livré

| Domaine | Contenu |
|---|---|
| `accounts` | Création, modification et clôture des pockets ; pockets et `totalBalance` dans les comptes |
| `shared` | `MoneyRequest` : validation des montants reçus, réutilisable pour les virements |
| `audit` | `PocketCreated` et `PocketClosed`, sans le nom choisi par le client |
| Base | Table `accounts.pocket` |

## 3. Comment ça marche

```mermaid
stateDiagram-v2
    [*] --> ACTIVE: création (compte actif, moins de 10 pockets, nom libre)
    ACTIVE --> ACTIVE: renommer, changer l'objectif
    ACTIVE --> CLOSED: clôture, si le solde est nul
    CLOSED --> CLOSED: nouvelle clôture, sans effet
```

Une pocket clôturée reste en base, mais disparaît de la liste. Son nom redevient libre.

| Situation | Réponse |
|---|---|
| Pocket inexistante ou d'un autre client | `404`, sans distinction |
| Onzième pocket active | `409 POCKET_LIMIT_REACHED` |
| Nom déjà pris dans le compte | `409 POCKET_NAME_TAKEN` |
| Clôture avec de l'argent dedans | `409 POCKET_NOT_EMPTY` |
| Modification d'une pocket clôturée | `409 POCKET_CLOSED` |
| Création sur un compte gelé | `422 ACCOUNT_NOT_ACTIVE` |

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Demandes simultanées | Le verrou par client de la PR 1, étendu aux pockets | Compter sans verrou | Deux demandes passeraient ensemble les contrôles de limite et de nom |
| Unicité du nom | Contrôle dans le code et index unique partiel en base | L'un des deux seulement | Le code donne une erreur claire, l'index garantit la règle |
| Lecture des soldes | Un seul appel groupé au ledger | Un appel par pocket | Pas de N+1 |
| Clôturer deux fois | Même réponse `200`, un seul événement d'audit | Une erreur | Un double clic ne doit pas inquiéter le client |
| Compte gelé | Pas de nouvelle pocket ; renommer et clôturer restent possibles | Tout bloquer | Ces actions ne déplacent pas d'argent |
| Majuscules | « Vacances » et « vacances » peuvent coexister | Comparaison sans casse | Règle plus simple, notée dans la spec |

## 5. Problèmes trouvés en relecture

- **Un double clic sur « Clôturer » n'était pas protégé.** La clôture ne prenait pas le verrou. Elle le prend maintenant, et un test envoie deux clôtures en même temps.
- **Un nom fait d'espaces Unicode passait la validation au renommage.** L'espace cadratin, par exemple, était accepté puis retiré, ce qui laissait un nom vide.

## 6. Écarts et dette

| Point | Quand |
|---|---|
| Un crédit peut arriver pendant la clôture : le verrou ne couvre pas le ledger | SPEC-004 |
| Un objectif peut être changé, pas retiré | À décider |
| Points ouverts de la [PR 1](SPEC-003-PR1-comptes.md) : IBAN affiché à un tiers, événements rejoués seulement au redémarrage, temps de démarrage | Inchangé |

## 7. Critères d'acceptation

| Critère | État |
|---|---|
| AC-1 à AC-9 | ✅ Faits (PR 1 et 2) |
| AC-10 pages web | ⬜ PR 3 |

## 8. Par où commencer la lecture du code

1. [`PocketService`](../../backend/src/main/java/com/novabank/accounts/application/PocketService.java) : le verrou et les contrôles.
2. [`Pocket`](../../backend/src/main/java/com/novabank/accounts/domain/Pocket.java) : les règles de la pocket.
3. [`MoneyRequest`](../../backend/src/main/java/com/novabank/shared/api/MoneyRequest.java) : la validation des montants, utile pour SPEC-004.
4. [`PocketsIntegrationTest`](../../backend/src/test/java/com/novabank/accounts/PocketsIntegrationTest.java) : le comportement attendu, critère par critère.
