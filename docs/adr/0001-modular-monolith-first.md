# ADR-0001 — Commencer par un monolithe modulaire, puis extraire

- **Statut** : Accepté
- **Date** : 2026-12-19

## Contexte
Je veux apprendre plusieurs architectures (monolithe modulaire, microservices event-driven, serverless) sur un seul projet,
avec ~2 h/jour et un laptop de 12 Go de RAM.

## Options envisagées
1. **Quatre implémentations parallèles** — montre chaque style, mais quadruple le travail ; aucune ne serait finie.
2. **Microservices dès le départ** — complexité distribuée (réseau, cohérence, déploiement) avant même d'avoir des frontières métier stables ; ~4 Go de RAM de plus.
3. **Monolithe modulaire (Spring Modulith), puis extraction progressive** — frontières vérifiées par le build, un seul déploiement, évolution documentée.

## Décision
Option 3. Chaque étape est figée dans une branche `arch/NN-*` créée depuis la précédente.

## Conséquences
- ✅ Un seul processus à lancer en phase 1 ; l'effort va au métier et à l'IA.
- ✅ Les règles (pas d'accès au `domain` d'un autre module, pas de FK entre schémas, communication par événements) rendent l'extraction mécanique.
- ✅ Récit de portfolio : *pourquoi* et *comment* chaque module a été extrait.
- ⚠️ Discipline requise : ArchUnit et `ApplicationModules.verify()` doivent bloquer la CI.
