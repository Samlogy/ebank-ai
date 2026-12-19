# ADR-0002 — Ledger en double entrée, écritures immuables

- **Statut** : Accepté
- **Date** : 2026-12-19

## Contexte
Il faut connaître le solde de chaque compte et de chaque pocket, de façon exacte, auditable et sûre en concurrence.

## Options envisagées
1. **Colonne `balance` modifiée à chaque opération** — simple, mais aucune traçabilité ; un bug corrompt l'argent sans laisser de trace.
2. **Ledger en double entrée** — chaque mouvement est une écriture équilibrée (somme = 0), insert-only ; le solde se déduit des postings.

## Décision
Option 2, avec une projection `ledger_balance` mise à jour dans la même transaction pour lire rapidement et verrouiller lors des débits.

## Conséquences
- ✅ L'argent ne peut ni apparaître ni disparaître : invariant vérifiable par un test.
- ✅ Historique complet ; une annulation = écriture d'extourne.
- ✅ Comptes, pockets et comptes internes de la banque (frais, compensation) partagent le même mécanisme.
- ⚠️ Projection à garder cohérente : test qui compare projection et recalcul complet.
- ⚠️ Concurrence : verrou pessimiste ordonné (voir SPEC-004) ; à mesurer et éventuellement revoir.
