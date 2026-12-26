# Synthèse — SPEC-004, PR 1/3 : ledger en double entrée

| | |
|---|---|
| PR | [#12](https://github.com/Samlogy/ebank-ai/pull/12), vers `develop` |
| Spec | [SPEC-004](../specs/SPEC-004-ledger-transfers.md), toujours *In Progress* |
| ADR liés | [0002](../adr/0002-double-entry-ledger.md) (double entrée), [0012](../adr/0012-pessimistic-ledger-locking.md) (verrouillage, nouveau) |
| Tests | 213 tests backend au vert, dont 43 pour le ledger |

## 1. En bref

Le vrai ledger remplace le bouchon à 0 €. Chaque mouvement d'argent est une écriture équilibrée, qui ne peut plus être modifiée ni supprimée. Le solde d'un compte est la somme de ses lignes.

Les clients voient encore 0 € : aucun virement n'existe avant la PR 2.

**À faire après le merge :** recréer la base locale. Les comptes ouverts avec le bouchon sont absents du ledger, et la page des comptes renverrait une erreur 500.

## 2. Ce qui a été livré

| Domaine | Contenu |
|---|---|
| `ledger` | Ouverture de compte, écriture, extourne, lecture des soldes |
| Base | 4 tables ; des triggers refusent de modifier ou supprimer une écriture ou un compte |
| Événement | `LedgerEntryPosted`, pour chaque écriture |
| `audit` | Trace de chaque écriture, sans libellé ni métadonnées |

## 3. Comment ça marche

```mermaid
sequenceDiagram
    participant P as Appelant
    participant L as LedgerService
    participant DB as PostgreSQL
    participant A as audit
    P->>L: post(écriture)
    L->>L: somme des lignes = 0 ?
    L->>DB: verrou sur les soldes, triés par ID
    L->>L: solde suffisant ?
    L->>DB: soldes, écriture et lignes, dans la même transaction
    L-->>P: identifiant de l'écriture
    L-->>A: LedgerEntryPosted (asynchrone)
```

| Situation | Refus |
|---|---|
| Lignes dont la somme n'est pas nulle, ligne à 0, moins de deux lignes | `ENTRY_NOT_BALANCED` |
| Un compte client ou une pocket deviendrait négatif | `INSUFFICIENT_FUNDS` |
| Devise différente de celle du compte | `CURRENCY_MISMATCH` |
| Compte inconnu | `LEDGER_ACCOUNT_NOT_FOUND` |
| Extourne d'une écriture inconnue | `ENTRY_NOT_FOUND` |
| Deuxième extourne de la même écriture | `ENTRY_ALREADY_REVERSED` |
| Extourne d'une extourne | `ENTRY_NOT_REVERSIBLE` |

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Débits simultanés | Verrou pessimiste, dans l'ordre des ID | Verrou optimiste et nouvel essai | 1,6 fois plus d'écritures par seconde sur un compte très sollicité, et rien à rejouer |
| Écritures immuables | Trigger | `REVOKE`, prévu par la spec | Essayé : sans effet sur un superutilisateur, et bloque l'insertion pour un propriétaire ordinaire |
| Extourne d'un argent déjà dépensé | Refusée | Compte client négatif | Seul un compte de la banque peut être négatif |
| Extourne d'une extourne | Refusée | Autorisée | L'écriture d'origine aurait de nouveau effet tout en étant marquée extournée |
| Compte absent du ledger | Erreur | Afficher 0 € | Un faux solde cacherait le problème |
| Auteur du code | Claude, à la demande du développeur | Développeur seul (zone 🧠) | Exception limitée à SPEC-004 |

## 5. Problèmes trouvés en relecture

- **Le test d'interblocage pouvait passer sans le tri des verrous.** Il dépendait du hasard. Un nouveau test vérifie l'ordre lui-même.
- **Les comptes du ledger pouvaient être modifiés en base.** Transformer un compte client en compte de la banque lui aurait permis d'être négatif. Un trigger le refuse.
- **L'événement ne disait pas quelle écriture était extournée.** Il contient maintenant `reversalOf`, et l'audit aussi.
- **Un refus annule toute la transaction de l'appelant**, même s'il attrape l'erreur. C'est voulu, mais ce n'était pas écrit. Le contrat le dit et un test le vérifie.
- **Une requête par compte partait pendant le verrou.** Les comptes sont maintenant lus en une fois, avant.

## 6. Écarts et dette

| Point | Quand |
|---|---|
| Un virement refusé devra être enregistré dans une autre transaction | PR 2 |
| Un crédit peut arriver pendant la clôture d'une pocket | PR 2 |
| Attente d'un verrou sans limite de temps | À décider |
| Compte de la banque partagé par tous les paiements carte : point d'attente possible | SPEC-007 |
| Libellé en clair dans le registre d'événements jusqu'à son traitement | À décider |

## 7. Critères d'acceptation

| Critère | État |
|---|---|
| AC-1 équilibre, AC-2 solde, AC-3 immuabilité, AC-4 extourne | ✅ Faits |
| AC-7 débits simultanés | 🟡 Prouvé pour le ledger, reste l'API (PR 2) |
| AC-5, AC-6, AC-8 à AC-13 virements | ⬜ PR 2 |
| AC-14 pages web | ⬜ PR 3 |

## 8. Par où commencer la lecture du code

1. [`LedgerCommands`](../../backend/src/main/java/com/novabank/ledger/api/LedgerCommands.java) : le contrat et les refus.
2. [`JournalEntry`](../../backend/src/main/java/com/novabank/ledger/domain/JournalEntry.java) et [`LedgerBalance`](../../backend/src/main/java/com/novabank/ledger/domain/LedgerBalance.java) : les règles.
3. [`LedgerService`](../../backend/src/main/java/com/novabank/ledger/application/LedgerService.java) : l'ordre des étapes.
4. [`LedgerIntegrationTest`](../../backend/src/test/java/com/novabank/ledger/LedgerIntegrationTest.java) : le comportement attendu, critère par critère.
