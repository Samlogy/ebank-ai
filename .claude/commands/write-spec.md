---
description: Rédige une nouvelle spec à partir d'une idée, au format du template
argument-hint: SPEC-XXX <sujet>
---

Rédige la spec **$ARGUMENTS** dans `docs/specs/`, à partir de `docs/specs/_TEMPLATE.md`.

1. Lis `CLAUDE.md`, `docs/roadmap.md`, les specs existantes et les ADR pour rester cohérent (modules, événements, conventions d'API).
2. Pose-moi d'abord **3 à 5 questions** sur les décisions métier qui changent le design. Attends mes réponses.
3. Rédige la spec : critères d'acceptation testables (Given/When/Then), contrat OpenAPI, modèle de données, événements, cas limites, hors périmètre.
4. Signale toute décision d'architecture qui mérite un ADR et propose-le.
5. Statut `Draft`. Je la passe moi-même en `Ready` après relecture.
6. Mets à jour la ligne correspondante dans `docs/roadmap.md`.
