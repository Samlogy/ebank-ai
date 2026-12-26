# Synthèse — SPEC-005, PR 2/3 : page « Mes opérations »

| | |
|---|---|
| PR | [#16](https://github.com/Samlogy/ebank-ai/pull/16), mergée (squash) dans `develop` le 26/12/2026 |
| Spec | [SPEC-005](../specs/SPEC-005-transaction-history.md), il reste les données de démo (PR 3) |
| Tests | 129 tests web au vert, et le parcours complet essayé dans Chromium |

## 1. En bref

Le client voit ses opérations regroupées par jour, les filtre, ouvre le détail d'une ligne à côté de la liste et exporte en CSV. Les filtres sont dans l'adresse de la page : recharger ou revenir en arrière retrouve la même vue.

**À savoir :** en local, l'historique est vide tant que les données de démonstration (PR 3) n'existent pas.

## 2. Ce qui a été livré

| Élément | Contenu |
|---|---|
| `/transactions` | Sept filtres, étiquettes à retirer une par une, liste par jour, chargement au défilement |
| Détail | Panneau à droite sur grand écran, volet en bas sur mobile |
| Export | Mêmes filtres que la liste, limite de 10 000 lignes indiquée |
| Accès | Lien « Mes opérations » dans le menu, « Voir les opérations » sur un compte |
| Menu | Passe à la ligne sur mobile (il débordait de l'écran) |

## 3. Comment ça marche

```mermaid
flowchart LR
    F[Formulaire ou étiquette] --> U[Adresse de la page]
    B[Précédent, lien, rechargement] --> U
    U -- filtres --> L[Liste, page par page]
    U -- filtres --> X[Export CSV]
    U -- "?transaction=id" --> D[Panneau de détail]
```

L'adresse est la seule source : le formulaire la modifie, la liste la lit.

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Application des filtres | Bouton « Filtrer » | À chaque frappe | Moins de requêtes et un historique de navigation propre |
| Suite de la liste | Défilement, plus un bouton | Défilement seul | Le clavier et les lecteurs d'écran en ont besoin |
| Détail | Chargé par son identifiant | Repris de la liste | Un lien direct marche même si la ligne n'est pas affichée |
| Export | Session vérifiée, puis téléchargement par le navigateur | Simple lien | Une session expirée mène à la connexion, pas à un fichier en échec |
| Jours | Heure de Paris | Heure du poste | Les mêmes jours que les filtres de l'API |

## 5. Problèmes trouvés en relecture

Aucun point bloquant. Corrigé ensuite :

- **Panneau hors de vue :** après un défilement, il s'ouvrait en haut de la page, ou sous toute la liste sur mobile.
- **Date à moitié saisie :** « Filtrer » ne faisait rien et n'expliquait rien.
- **Focus clavier perdu** quand le bouton utilisé disparaissait.
- **Export avec une session expirée :** téléchargement en échec, sans retour à la connexion.
- **Lien piégé :** `?transaction=export.csv` déclenchait un export dans l'audit du client.
- **Tests trop faibles :** retour arrière, enchaînement des pages sur grand écran, lien direct.

En préparant cette PR, une faille est aussi apparue dans la PR 1 : l'IBAN masqué, montré à l'autre partie d'un virement, permettait de retrouver l'IBAN complet. Elle est corrigée dans [#15](https://github.com/Samlogy/ebank-ai/pull/15).

## 6. Vérification dans un navigateur

Essai dans Chromium avec le vrai backend, PostgreSQL, Redis et Keycloak :

| Étape | Résultat |
|---|---|
| Virement de 30 € d'Alice à Bob | Visible chez les deux, avec le bon nom et le bon sens |
| Défilement sur 101 opérations | Toutes affichées, aucune en double |
| Filtres, rechargement, « Précédent » | Même vue retrouvée |
| Export filtré | 22 lignes, comme la liste |
| Panneau après défilement, 390 et 1 280 px | Visible, et la liste ne bouge pas |
| Export sans session | Page de connexion |

Les 100 paiements par carte de l'essai ont été insérés à la main dans l'historique. Cet essai n'est pas dans la CI. Firefox, Safari et un lecteur d'écran n'ont pas été essayés.

## 7. Écarts et dette

| Point | Quand |
|---|---|
| Un lien ouvert sans être connecté mène au tableau de bord après la connexion, sans les filtres (vrai pour toutes les pages) | À décider |
| Pas de champ pour la catégorie : le filtre marche seulement par l'adresse | SPEC-015 |
| Un montant de 0 est accepté par l'API, mais refusé par le formulaire | À décider |
| Échap ferme le panneau seulement si le focus est dedans | À décider |

## 8. Critères d'acceptation

| Critère | État |
|---|---|
| AC-1 à AC-6, AC-8 | ✅ PR 1 |
| AC-9 page web | ✅ Fait |
| AC-7 données de démo | ⬜ PR 3 : antidater une écriture demande de modifier `ledger/domain`, zone réservée |

## 9. Par où commencer la lecture du code

1. [`transaction-filters.ts`](../../web/src/app/features/transactions/transaction-filters.ts) : de l'adresse au formulaire, et retour.
2. [`transaction-list.ts`](../../web/src/app/features/transactions/transaction-list.ts) : le chargement page par page et le focus.
3. [`transaction-detail.ts`](../../web/src/app/features/transactions/transaction-detail.ts) : le panneau.
4. [`transactions.spec.ts`](../../web/src/app/features/transactions/transactions.spec.ts) : le comportement attendu.
