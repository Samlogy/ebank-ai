# Workflow Git

## Branches

```
master                         version la plus avancée, README portfolio
develop                        intégration (cible de toutes les PR)
feature/SPEC-XXX-<slug>        une spec = une branche = une PR (créée par Claude)
fix/<slug>                     correctifs

arch/01-modular-monolith       figée en fin de phase 1 (+ tag v1.0)
arch/02-microservices-events   créée DEPUIS arch/01, figée en fin de phase 2 (v2.0)
arch/03-serverless             créée DEPUIS arch/02 (v3.0)
```

### Règles
- Les branches `arch/*` sont des **instantanés en lecture seule** : on ne les modifie plus une fois figées.
  Tout le travail se fait dans `develop`.
- Fin de phase : `develop` → `master` (PR), puis `git branch arch/0N-… master && git tag v N.0`.
- Protéger `master`, `develop` et `arch/*` dans GitHub : PR obligatoire, CI verte obligatoire, pas de force-push.

## Cycle d'une spec

```
1. /write-spec SPEC-XXX <sujet>     → Claude rédige (Draft), je relis → Ready
2. /implement-spec SPEC-XXX         → branche, tests, code, PR vers develop
3. Relecture locale (spec-reviewer) → Claude corrige, puis ouvre la PR
4. CI verte et aucun point bloquant → Claude merge dans develop (squash)
5. Claude écrit la synthèse dans docs/syntheses/ → spec en Done
```

## Commits — Conventional Commits
```
feat(accounts): create pocket (SPEC-003)
fix(payments): reject zero amount (SPEC-004)
test(ledger): concurrent debits never overdraw
docs(adr): 0005 pessimistic locking
chore(ci): cache maven
```

## Règle d'apprentissage
Après chaque PR de Claude, à l'aide de la synthèse, je dois pouvoir **expliquer chaque fichier modifié**.
Si je ne peux pas, je demande à Claude de m'expliquer, ou je réécris la partie.
