# Synthèse — SPEC-006, PR 2/2 : virement groupé, pages web

| | |
|---|---|
| PR | [#19](https://github.com/Samlogy/ebank-ai/pull/19), empilée sur la [#18](https://github.com/Samlogy/ebank-ai/pull/18) |
| Spec | [SPEC-006](../specs/SPEC-006-bulk-transfer.md), en cours |
| Tests | 174 tests web au vert, avec une API simulée |

## 1. En bref

Le client saisit ses bénéficiaires dans un tableau ou les importe d'un fichier CSV. La banque contrôle le lot, il confirme, puis il voit le résultat ligne par ligne.

**Les écrans ne marchent pas encore avec le vrai backend.** Ils attendent `BulkTransferService`, que tu dois écrire (🧠, PR #18). Merger la #18 d'abord.

## 2. Ce qui a été livré

| Élément | Contenu |
|---|---|
| `/bulk-transfers/new` | Tableau de 2 à 50 lignes, import CSV, total toujours visible, puis récapitulatif |
| `/bulk-transfers/:id` | Résultat ligne par ligne, ou confirmation après le code OTP |
| Accès | Lien « Payer plusieurs bénéficiaires en une fois » sur la page de virement |

## 3. Comment ça marche

```mermaid
flowchart LR
    S[Tableau ou CSV] -- Vérifier --> P{Contrôle de la banque}
    P -- erreurs --> S
    P -- aucune erreur --> R[Récapitulatif et avertissements]
    R -- Modifier --> S
    R -- Confirmer --> D[Résultat ligne par ligne]
    R -- code OTP demandé --> K[Keycloak]
    K --> C[Le client confirme le lot]
    C --> D
```

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Erreur d'IBAN de la banque | Rattachée à l'IBAN | Au numéro de ligne | Elle reste sur la bonne ligne si le client en ajoute ou en supprime |
| CSV contenant une erreur | Rien n'est importé, toutes les erreurs sont listées | Garder les lignes justes | Elles seraient payées deux fois une fois le fichier corrigé et réimporté |
| Encodage | UTF-8, sinon Windows-1252 | UTF-8 seul | Excel en français enregistre souvent en Windows-1252 |
| Total | Calcul en centimes entiers | Nombres JavaScript | Aucun arrondi |
| Lecture du CSV | Écrite ici, une cinquantaine de lignes | Une bibliothèque | Pas de dépendance pour un format à trois colonnes |

## 5. Problèmes trouvés en relecture

Un point bloquant, corrigé :

- **Double paiement par l'import :** un fichier avec une erreur était importé quand même. Le corriger puis le réimporter ajoutait toutes ses lignes une seconde fois.

Corrigé aussi :

- **Mauvais compte affiché :** changer de compte pendant la vérification affichait le nouveau au récapitulatif, alors que l'ancien aurait été débité.
- **Message faux :** après un envoi resté sans réponse, modifier le lot pouvait afficher « Rien n'a été débité ». L'avertissement reste maintenant à l'écran jusqu'au prochain lot.
- **Colonnes du CSV inversées :** un libellé « 12 » aurait été payé 12 €. L'en-tête est maintenant contrôlé.
- **Total incomplet :** la page dit combien de montants invalides n'y sont pas comptés.
- **Solde insuffisant :** le récapitulatif prévient avant l'envoi.
- **Tests trop faibles :** clé d'idempotence après une modification, réimport d'un fichier corrigé, et total de la banque.

## 6. Vérification dans un navigateur

Le formulaire vide (1 100 px) et un lot refusé (420 px) ont été affichés dans Firefox, avec une API simulée. Le parcours complet reste à essayer avec le vrai backend, une fois le service écrit.

## 7. Dette

| Point | Quand |
|---|---|
| Parcours complet, code OTP compris, jamais essayé | Après `BulkTransferService` |
| Un client qui quitte la page sans réponse, puis refait le lot, peut être débité deux fois. Un message l'avertit, rien ne l'empêche | À décider, comme pour SPEC-004 |
| Importer deux fois un même fichier juste double les lignes. Le récapitulatif signale les bénéficiaires en double, sans bloquer | À décider |
| Un CSV sans en-tête aux colonnes inversées n'est pas détecté si le libellé est un nombre | Accepté : le récapitulatif montre chaque montant |

## 8. Critères d'acceptation

| Critère | État |
|---|---|
| AC-1 à AC-8 | ⬜ Tests écrits, en attente de `BulkTransferService` (PR 1) |
| AC-9 pages web | ✅ Fait, testé avec une API simulée |

## 9. Par où commencer la lecture du code

1. [`bulk-transfer-new.ts`](../../web/src/app/features/bulk-transfers/bulk-transfer-new.ts) : la saisie, l'import et l'envoi.
2. [`csv-import.ts`](../../web/src/app/features/bulk-transfers/csv-import.ts) : la lecture du fichier.
3. [`bulk-transfer-form.ts`](../../web/src/app/features/bulk-transfers/bulk-transfer-form.ts) : les règles et le total.
4. [`bulk-transfers.spec.ts`](../../web/src/app/features/bulk-transfers/bulk-transfers.spec.ts) : le comportement attendu.
