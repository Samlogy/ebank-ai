# Synthèse — SPEC-004, PR 3/3 : pages de virement

| | |
|---|---|
| PR | [#14](https://github.com/Samlogy/ebank-ai/pull/14), mergée (squash) dans `develop` le 26/12/2026 |
| Spec | [SPEC-004](../specs/SPEC-004-ledger-transfers.md), terminée avec cette PR |
| Tests | 103 tests web au vert, et le parcours complet essayé dans Chromium |

## 1. En bref

Le client saisit un virement, le vérifie sur un récapitulatif, puis voit le résultat. Au-delà de 500 €, il saisit un code OTP dans Keycloak, revient sur le virement et le confirme lui-même. Les 14 critères de SPEC-004 sont couverts.

**À savoir :** tous les comptes sont à 0 € jusqu'aux données de démonstration de SPEC-005. En local, un virement sera donc refusé faute de solde.

## 2. Ce qui a été livré

| Élément | Contenu |
|---|---|
| `/transfers/new` | Compte ou pocket à débiter, IBAN ou compte à soi, montant, libellé, puis récapitulatif |
| `/transfers/:id` | Résultat, ou confirmation d'un virement en attente |
| Intercepteur HTTP | Un `401 STEP_UP_REQUIRED` ne relance plus une connexion simple |
| Menu | « Faire un virement », visible pour les clients seulement |

## 3. Comment ça marche

```mermaid
sequenceDiagram
    actor C as Client
    participant P as Page
    participant B as Backend
    participant K as Keycloak
    C->>P: Confirmer 600 €
    P->>B: POST /transfers (clé du formulaire)
    B-->>P: 401 STEP_UP_REQUIRED, identifiant du virement
    P->>K: connexion avec OTP
    K-->>P: retour sur /transfers/{id}
    Note over P: rien n'est encore débité
    C->>P: Confirmer
    P->>B: POST /transfers/{id}/confirm
    B-->>P: EXECUTED
```

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Clé d'idempotence | Une par formulaire | Une par clic | Réessayer ne doit pas débiter deux fois |
| Retour après l'OTP | Le client confirme | Exécution automatique | Il doit revoir le montant et le bénéficiaire |
| Réponse jamais reçue | « Réessayez sur cette page » | « Le virement a échoué » | Il a peut-être été exécuté |
| IBAN | Clé de contrôle vérifiée dans la page | Laisser la banque répondre | Une faute de frappe se voit tout de suite |
| Nom des comptes | Libellé et fin de l'IBAN | Libellé seul | Trois comptes épargne peuvent porter le même nom |

## 5. Problèmes trouvés en relecture

Aucun point bloquant. Corrigé ensuite :

- **Message faux :** un refus de la banque pouvait s'afficher comme une réponse jamais reçue.
- **Impasse :** si une première demande avait pu passer, modifier le formulaire donnait toujours la même erreur. Un bouton « Nouveau virement » repart avec une nouvelle clé.
- **Retour forcé :** un client parti sur une autre page pendant l'envoi y était ramené de force.
- **Lecteurs d'écran :** le focus va sur le titre à chaque étape.
- **Tests trop faibles :** session expirée, et montant modifié après un échec.

## 6. Vérification dans un navigateur

Essai dans Chromium avec le vrai backend, PostgreSQL, Redis et Keycloak, sur un solde ajouté à la main :

| Étape | Résultat |
|---|---|
| 30 € vers un autre client | Exécuté sans OTP |
| 600 € | OTP demandé ; rien n'est débité au retour ; exécuté après confirmation |
| 5 000 € | Refusé : plafond dépassé |

Cet essai n'est pas dans la CI. Firefox, Safari et un lecteur d'écran n'ont pas été essayés.

## 7. Dette restante de SPEC-004

| Point | Quand |
|---|---|
| Un client qui quitte la page sans réponse, puis refait le virement, peut être débité deux fois. Un message l'avertit, rien ne l'empêche | À décider |
| Le seuil OTP porte sur chaque virement : 4 × 500 € passent sans code | À décider |
| Un OTP saisi vaut pour tous les virements de la session | À décider |
| Perte de l'application OTP : il faut un administrateur | À décider |
| Pas de délai maximal d'attente du verrou client | À décider |
| Le compte débité n'est pas affiché sur la page de confirmation (absent de l'API) | À décider |
| Aucun solde de démonstration | SPEC-005 |

## 8. Par où commencer la lecture du code

1. [`transfer-new.ts`](../../web/src/app/features/transfers/transfer-new.ts) : l'envoi, la clé et les trois issues possibles.
2. [`transfer-form.ts`](../../web/src/app/features/transfers/transfer-form.ts) : la validation.
3. [`transfer-detail.ts`](../../web/src/app/features/transfers/transfer-detail.ts) : la confirmation après l'OTP.
4. [`transfers.spec.ts`](../../web/src/app/features/transfers/transfers.spec.ts) : le comportement attendu.
