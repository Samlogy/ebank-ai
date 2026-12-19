# SPEC-015 — Catégorisation des transactions par IA

| Champ | Valeur |
|---|---|
| Statut | Ready |
| Module(s) | `ai` (`ai/categorization`), `transactions` |
| Phase / semaine | Phase 1 / S7 |
| Implémenté par | Claude |
| Dépend de | SPEC-005, SPEC-012 (jeu `categorization.csv`) |
| ADR liés | — |

## 1. Contexte et objectif
Transformer « CB CARREFOUR CITY 1234 PARIS 15 » en `{ merchant: "Carrefour City", category: "GROCERIES" }`.
Objectif : **qualité maximale pour un coût minimal** → règles d'abord, cache ensuite, LLM en dernier recours.

## 2. User stories
- En tant que **client**, je veux que mes transactions soient classées automatiquement.
- En tant que **client**, je veux corriger une catégorie et que ma correction soit retenue.

## 3. Critères d'acceptation
- [ ] **AC-1** — Taxonomie fixe : `GROCERIES, RESTAURANTS, TRANSPORT, HOUSING, UTILITIES, SUBSCRIPTIONS, SHOPPING, HEALTH, LEISURE, TRAVEL, INCOME, TRANSFER, SAVINGS, FEES, OTHER`.
- [ ] **AC-2** — **Règles** : virements internes → `TRANSFER`, pockets → `SAVINGS`, salaire → `INCOME`, frais bancaires → `FEES` (sans LLM, `category_source = RULE`).
- [ ] **AC-3** — **Cache** : libellé normalisé (majuscules, suppression des chiffres, dates, villes et références) → résultat stocké dans `ai.merchant_category` ; un libellé déjà vu ne déclenche **aucun** appel LLM.
- [ ] **AC-4** — **LLM** : les libellés inconnus sont traités **par lots** (jusqu'à 25 ou toutes les 10 s) avec un modèle léger et une **sortie structurée validée** (`merchant`, `category` de la taxonomie, `confidence`) ; sortie invalide → une nouvelle tentative avec l'erreur, puis `OTHER`.
- [ ] **AC-5** — Given `confidence < 0.6`, Then `OTHER` + flag `needsReview`.
- [ ] **AC-6** — Given `PATCH /api/v1/transactions/{id}/category { category, applyToSimilar: true }`, Then la catégorie est corrigée (`USER`) et une **règle client** est créée pour ce libellé normalisé ; les futures transactions similaires de ce client l'utilisent en priorité.
- [ ] **AC-7** — Given `TransactionCategorized`, Then `transactions` et `analytics` se mettent à jour.
- [ ] **AC-8** — Given le jeu `categorization.csv` (SPEC-012), Then **accuracy ≥ 90 %** ; coût moyen par transaction et taux de cache affichés dans le rapport.
- [ ] **AC-9** — Given la seed complète (12 mois × 2 clients), When on catégorise tout, Then moins de **15 %** des libellés passent par le LLM (le reste : règles + cache).
- [ ] **AC-10** — Web : badge de catégorie sur chaque transaction, menu de correction avec option « appliquer aux similaires ».

## 4. Contrat API
```yaml
paths:
  /api/v1/transactions/{id}/category:
    patch:
      requestBody:
        content:
          application/json:
            schema: { properties: { category: { type: string }, applyToSimilar: { type: boolean, default: true } } }
  /api/v1/admin/categorization/backfill: { post: { summary: "Recatégoriser l'historique (ADMIN)" } }
```

## 5. Modèle de données
Schéma `ai` : `merchant_category(normalized_label PK, merchant, category, confidence, source, created_at)`, `customer_category_rule(customer_id, normalized_label, category, PK(customer_id, normalized_label))`.

## 6. Événements
Consomme `TransactionRecorded` ; publie `TransactionCategorized { transactionId, category, merchant, source }`.

## 7. Règles métier et cas limites
- Seul le libellé normalisé est envoyé au LLM : **jamais** de nom de personne ni d'IBAN (les virements entre personnes sont déjà traités par règle).
- Ordre de priorité : règle client > règle globale > cache > LLM.

## 8. Exigences non fonctionnelles
Traitement asynchrone : la création d'une transaction n'attend jamais le LLM.

## 9. UI
Couleur et icône par catégorie, cohérentes avec les analytics.

## 10. Hors périmètre
Catégories personnalisées par le client, sous-catégories.

## 11. Notes pour l'implémentation
Comparer deux modèles (léger vs standard) sur le jeu d'évaluation et documenter le compromis coût/qualité dans `docs/evals/`.
