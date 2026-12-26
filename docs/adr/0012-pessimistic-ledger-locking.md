# ADR-0005 — Verrou pessimiste ordonné sur les soldes du ledger

- **Statut** : Accepté
- **Date** : 2026-12-26

## Contexte
Deux débits simultanés ne doivent jamais rendre un compte négatif (SPEC-004, AC-7).
Le contrôle de solde et la mise à jour de `ledger_balance` doivent donc se faire sans qu'une autre écriture s'intercale.

## Options envisagées
1. **Verrou pessimiste** (`SELECT … FOR UPDATE`) — les écritures sur un même compte s'attendent. Il faut toujours verrouiller dans le même ordre, sinon deux virements croisés se bloquent mutuellement.
2. **Verrou optimiste et nouvel essai** — aucune attente, mais chaque conflit annule la transaction, qu'il faut rejouer. Le code de reprise s'impose à tous les appelants.

Mesures sur le poste de développement : PostgreSQL 17 seul en conteneur, `pgbench`, 10 clients, 2 essais de 5 s par cas.
Chaque transaction lit 2 soldes, les met à jour et insère 2 lignes.

| Cas | Pessimiste | Optimiste |
|---|---|---|
| Toutes les écritures sur les 2 mêmes comptes | 528 à 577 réussies/s | 327 réussies/s, environ 80 % de tentatives annulées |
| 1 000 comptes | 2 256 à 2 268 réussies/s | 1 676 à 1 953 réussies/s |

Ces chiffres comparent les deux options entre elles. Ils ne donnent pas le débit de l'application, qui ajoute Hibernate et les événements.

## Décision
Option 1 : verrouiller les lignes `ledger_balance` de l'écriture, triées par ID, puis contrôler le solde sur ces lignes.

## Conséquences
- ✅ Pas de solde négatif ni d'interblocage : deux tests de concurrence le vérifient dans la CI.
- ✅ Une écriture acceptée n'a pas besoin d'être rejouée.
- ⚠️ Le verrou dure jusqu'à la fin de la transaction de l'appelant : ne pas y faire d'appel réseau.
- ⚠️ Un appelant qui passe plusieurs écritures dans une même transaction perd la garantie d'ordre. Préférer une seule écriture à plusieurs postings (SPEC-006).
- ⚠️ Un compte interne de la banque très sollicité (paiements carte, SPEC-007) devient un point d'attente. À mesurer à ce moment-là.
