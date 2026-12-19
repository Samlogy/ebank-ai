# SPEC-018 — Analytics : entrées, sorties, catégories

| Champ | Valeur |
|---|---|
| Statut | Ready |
| Module(s) | `analytics` (+ `ai` pour les insights) |
| Phase / semaine | Phase 1 / S7 |
| Implémenté par | Claude |
| Dépend de | SPEC-005, SPEC-015 |
| ADR liés | — |

## 1. Contexte et objectif
Donner au client une vue claire de son argent : entrées et sorties par mois, répartition par catégorie, principaux commerçants,
évolution par rapport au mois précédent, et un court **résumé rédigé par l'IA** à partir de chiffres calculés en SQL.

## 2. User stories
- En tant que **client**, je veux voir combien j'ai gagné et dépensé chaque mois sur les 12 derniers mois.
- En tant que **client**, je veux savoir où part mon argent et comment ça évolue.

## 3. Critères d'acceptation
- [ ] **AC-1** — Given `TransactionRecorded` et `TransactionCategorized`, Then la table d'agrégats `monthly_summary(customer, account, month, category, direction)` est mise à jour **incrémentalement** ; une recatégorisation déplace le montant de l'ancienne vers la nouvelle catégorie.
- [ ] **AC-2** — Given `GET /api/v1/analytics/cashflow?from=2026-01&to=2026-12&accountId?`, Then entrées, sorties et solde net par mois.
- [ ] **AC-3** — Given `GET /api/v1/analytics/categories?from&to&direction=OUT&sort=amount|change&order=desc`, Then total par catégorie, part en %, variation vs période précédente de même durée.
- [ ] **AC-4** — Given `GET /api/v1/analytics/merchants?from&to&limit=10`, Then top commerçants (montant, nombre de transactions).
- [ ] **AC-5** — Given les mouvements entre ses propres comptes et pockets, Then ils sont **exclus** des entrées/sorties (sinon les chiffres sont faux).
- [ ] **AC-6** — Given `POST /api/v1/analytics/insights { month }`, Then l'IA rédige 3 à 5 phrases **à partir d'un JSON de chiffres fourni** (pas d'accès aux transactions brutes) ; un test vérifie que **chaque nombre cité dans le texte existe dans le JSON source**. Résultat mis en cache jusqu'à ce que les données du mois changent.
- [ ] **AC-7** — Given une reconstruction (`POST /api/v1/admin/analytics/rebuild`), Then les agrégats recalculés depuis `transactions` sont identiques aux agrégats incrémentaux (test de cohérence).
- [ ] **AC-8** — Web : page `/analytics` : histogramme entrées/sorties par mois, donut des catégories, tableau triable et filtrable (période, compte, sens), top commerçants, carte « Résumé du mois ». Clic sur une catégorie → `/transactions` pré-filtré.

## 4. Contrat API
```yaml
paths:
  /api/v1/analytics/cashflow:    { get: { parameters: [from, to, accountId] } }
  /api/v1/analytics/categories:  { get: { parameters: [from, to, accountId, direction, sort, order] } }
  /api/v1/analytics/merchants:   { get: { parameters: [from, to, accountId, limit] } }
  /api/v1/analytics/insights:    { post: { requestBody: { content: { application/json: { schema: { properties: { month: { type: string, example: "2026-11" } } } } } } } }
```

## 5. Modèle de données
Schéma `analytics` : `monthly_summary(customer_id, account_id, month DATE, category, direction, total NUMERIC(19,4), tx_count, PK(...))`,
`merchant_summary(customer_id, month, merchant, total, tx_count)`, `insight(customer_id, month, text, data_hash, model, created_at)`.

## 6. Événements
Consomme `TransactionRecorded`, `TransactionCategorized`.

## 7. Règles métier et cas limites
- Mois en fuseau `Europe/Paris`.
- Variation : si la période précédente vaut 0 → `null` (pas d'infini).
- Insights : uniquement des constats, **aucun conseil financier** (le prompt l'interdit, l'eval le vérifie).

## 8. Exigences non fonctionnelles
Réponses < 100 ms (agrégats pré-calculés). C'est la base du passage CQRS par événements de la phase 2.

## 9. UI
Librairie de graphiques au choix (ECharts ou Chart.js), couleurs de catégories partagées avec SPEC-015, états vides soignés.

## 10. Hors périmètre
Budgets mensuels avec alertes (bonus), prévisions, export des graphiques.

## 11. Notes pour l'implémentation
Le motif « l'IA rédige, le SQL calcule » est à mettre en avant dans le README : il évite les chiffres inventés.
