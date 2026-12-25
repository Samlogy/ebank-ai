---
description: Implémente une spec de docs/specs de bout en bout et ouvre une PR vers develop
argument-hint: SPEC-XXX
---

Implémente la spec **$ARGUMENTS** en suivant strictement `CLAUDE.md`.

## Étapes

1. **Lire** `docs/specs/$ARGUMENTS-*.md`, `CLAUDE.md` et les ADR cités.
   - Si le statut n'est pas `Ready` → arrête-toi et dis-le.
   - Si la spec touche une zone 🧠 (CLAUDE.md §5) → limite-toi à ce que la spec attribue à Claude, et signale-le.
2. **Questions** : liste les ambiguïtés ou contradictions avec `CLAUDE.md`. S'il y en a, pose-les et **attends** avant de coder.
3. **Branche** :
   ```bash
   git checkout develop && git pull
   git checkout -b feature/$ARGUMENTS-<slug-court>
   ```
4. **Plan** : présente un plan court (fichiers créés/modifiés, migrations, tests par AC). Passe la spec en `In Progress`.
5. **Tests d'abord** : un test par critère d'acceptation, nommé d'après lui (ex. `AC3_shouldReturnOnlyOwnAccounts`).
6. **Implémenter** par petites étapes avec des commits Conventional Commits : `feat(<module>): <quoi> ($ARGUMENTS)`.
7. **Vérifier** :
   ```bash
   cd backend && ./mvnw verify
   cd web && npx ng test --watch=false && npx ng build
   ```
   Tout doit être vert. Ne désactive jamais un test pour faire passer le build.
8. **Relecture** : lance le sous-agent `spec-reviewer` sur le diff et corrige ce qu'il remonte.
9. **Clôturer** : coche les AC dans la spec, statut `In Review`, mets à jour le README si besoin.
10. **PR** :
    ```bash
    git push -u origin HEAD
    gh pr create --base develop --title "$ARGUMENTS: <titre>" --body-file <corps rempli depuis .github/pull_request_template.md>
    ```
11. **Merge** : attendre la CI. Si elle est verte, la relecture sans point bloquant et aucune question en attente :
    ```bash
    gh pr merge <n°> --squash
    ```
    Si la commande est refusée, ne pas contourner : le signaler et laisser l'utilisateur merger.
12. **Synthèse** : après le merge, repartir de `develop` à jour et écrire `docs/syntheses/$ARGUMENTS-<slug>.md`
    (livré, décisions retenues et écartées avec la raison, problèmes rencontrés, dette, AC, diagrammes Mermaid si utiles).
    La committer sur la branche suivante, ou dans une petite PR `docs`. Passer la spec en `Done` si tout est livré.
13. **Résumé final** : lien de la PR et de la synthèse, AC couverts, décisions prises, points à relire en priorité, dette éventuelle.

## Interdits
- Pousser directement sur `develop` / `master` / `arch/*`, merger vers `master` / `arch/*`, `--force`.
- Modifier une migration Flyway déjà mergée.
- Ajouter une dépendance ou un service Docker sans demander.
