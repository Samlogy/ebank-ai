# Synthèse — SPEC-006, PR 1/2 : virement groupé, backend

| | |
|---|---|
| PR | [#18](https://github.com/Samlogy/ebank-ai/pull/18), en brouillon |
| Spec | [SPEC-006](../specs/SPEC-006-bulk-transfer.md), en cours |
| ADR | [0005](../adr/0005-bulk-transfer-all-or-nothing.md), proposé |
| Tests | 421 tests backend : 398 au vert, et les 23 tests d'exécution rouges, en attente du service |

## 1. En bref

Tout ce qui entoure un virement groupé est prêt : contrat d'API, contrôle des lignes, tables, plafond, historique et audit. **L'exécution n'est pas écrite.** `BulkTransferService` est vide, car `payments/application` est une zone 🧠. Les quatre endpoints répondent donc 500 en attendant.

La CI est rouge jusqu'à ce que ce service existe. Ne pas merger avant.

## 2. Ce qui a été livré

| Domaine | Contenu |
|---|---|
| `payments/api` | Prévisualiser, créer, consulter, confirmer ; erreurs par ligne (`lines[3].iban`) |
| `payments/domain` | `BulkTransfer` et ses lignes, `BulkTransferCheck` (contrôle ligne par ligne) |
| Plafond | Virements simples et groupés comptent ensemble, dans les deux sens |
| `accounts` | Recherche de plusieurs IBAN, et contrôle de plusieurs bénéficiaires, en un nombre fixe de requêtes |
| `transactions` | « Virement groupé (N) » pour celui qui paie, le libellé du lot pour les bénéficiaires |
| `audit` | Cinq événements, sans IBAN ni libellé |

## 3. Ce qu'il te reste à écrire

Dans `payments/application` : les quatre méthodes de [`BulkTransferService`](../../backend/src/main/java/com/novabank/payments/application/BulkTransferService.java), et l'expiration des lots dans [`TransferHousekeeping`](../../backend/src/main/java/com/novabank/payments/application/TransferHousekeeping.java).

```bash
cd backend && ./mvnw test -Dtest=BulkTransfersIntegrationTest          # tout
cd backend && ./mvnw test -Dtest='BulkTransfersIntegrationTest#AC8*'   # un critère
```

Ordre conseillé, du plus simple au plus délicat :

| Étape | Tests | À quoi penser |
|---|---|---|
| 1. Prévisualiser | `AC7`, `AC8`, `shouldCheckTheSourceAccount` | `findByIbans` puis `BulkTransferCheck.of`. Un refus est audité ici aussi |
| 2. Exécuter | `AC1`, `AC2` | Une seule écriture, un crédit par ligne, même si un bénéficiaire revient |
| 3. Refuser faute de solde | `AC3` | Le refus du ledger annule la transaction : où enregistrer le lot `REJECTED` ? |
| 4. Idempotence et plafond | `AC5`, `AC6` | Que faut-il verrouiller avant de lire quoi que ce soit ? |
| 5. Code OTP | `AC4` | Tout est contrôlé à nouveau à la confirmation |
| 6. Charge | `shouldNeverOverdraw…`, `shouldNotDeadlock…` | Doivent passer sans rien ajouter |

[`TransferService`](../../backend/src/main/java/com/novabank/payments/application/TransferService.java) règle déjà les mêmes questions pour un virement simple.

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Une ligne en erreur | Tout ou rien | Exécution partielle | Un seul état à comprendre et à rejouer |
| Ledger | Une écriture à N+1 postings | N écritures | Un seul verrouillage ordonné, un seul événement |
| Verrous | Tous les comptes, triés (ADR-0012) | Le compte source seul, comme le demandait la spec | Un crédit met aussi à jour un solde : deux lots croisés pourraient se bloquer |
| Libellé vu par le bénéficiaire | Celui du lot | Celui de sa ligne | Le ledger n'a qu'un libellé par écriture |
| Montant invalide | Erreur de sa ligne, avec toutes les autres | `400` | Le client corrige tout en une fois |
| Type de l'écriture | `TRANSFER`, avec la référence `BULK_TRANSFER` | Un nouveau type | Les filtres de l'historique continuent de marcher |

## 5. Problèmes trouvés en relecture

Aucun point bloquant. Corrigé ensuite :

- **Tests trop faibles :** des implémentations fautives seraient passées. Par exemple, un lot annoncé refusé mais resté en attente, des lignes fusionnées, ou un plafond dépassé par deux lots simultanés.
- **IBAN contenant un caractère nul :** il aurait donné une erreur 500. Le défaut existait déjà pour les virements simples ; il est corrigé pour les deux.
- **Contrat de la spec :** des codes d'erreur manquaient.

Les tests d'exécution ont été essayés sur une implémentation jetable, hors du dépôt et supprimée depuis : ils passent tous. Un test qui reste rouge signale donc un défaut du service.

## 6. Dette

| Point | Quand |
|---|---|
| Rembourser une seule ligne demande un nouveau virement : l'extourne annule tout le lot | Accepté (ADR-0005) |
| Chaque bénéficiaire voit le libellé du lot : l'écran doit prévenir le client | PR 2 |
| Prévisualiser permet de tester 50 IBAN par appel. C'est audité, pas limité | À décider |
| `BulkTransferExecuted` n'a pas encore de notification | SPEC-016 |

## 7. Critères d'acceptation

| Critère | État |
|---|---|
| AC-1 à AC-8 | ⬜ Tests écrits, en attente de `BulkTransferService` |
| AC-9 pages web | ⬜ PR 2 |

## 8. Par où commencer la lecture du code

1. [`BulkTransfersIntegrationTest`](../../backend/src/test/java/com/novabank/payments/BulkTransfersIntegrationTest.java) : le comportement attendu.
2. [`BulkTransferCheck`](../../backend/src/main/java/com/novabank/payments/domain/BulkTransferCheck.java) : le contrôle des lignes.
3. [`BulkTransfer`](../../backend/src/main/java/com/novabank/payments/domain/BulkTransfer.java) : le cycle de vie.
4. [`TransactionProjection`](../../backend/src/main/java/com/novabank/transactions/application/TransactionProjection.java) : le libellé de l'historique.
