# Synthèse — SPEC-003, PR 3/3 : pages comptes et clôture

| | |
|---|---|
| PR | [#10](https://github.com/Samlogy/ebank-ai/pull/10), mergée (squash) dans `develop` le 26/12/2026 |
| Spec | [SPEC-003](../specs/SPEC-003-accounts-pockets.md), terminée avec cette PR |
| Taille | 21 fichiers, environ 1 030 lignes ajoutées, dont 360 de tests et 85 de documentation |
| Tests | 73 tests web et 168 tests backend au vert |

## 1. En bref

Le client voit ses comptes sur `/accounts`, et le détail de chacun sur `/accounts/:id`. Il peut y ouvrir un compte épargne, copier son RIB, créer et clôturer des pockets. Les 10 critères de SPEC-003 sont couverts.

Les pages ont été vérifiées par des tests de composant, pas dans un navigateur. Les soldes valent 0 € jusqu'à SPEC-004.

## 2. Ce qui a été livré

| Élément | Contenu |
|---|---|
| Page `/accounts` | Comptes en cartes, solde total, ouverture d'un compte épargne |
| Page `/accounts/:id` | Soldes, IBAN masqué, pockets avec leur progression, copie du RIB |
| `MoneyPipe` | Affichage des montants en français, sans conversion en `number` |
| `problemOf` | Lecture des erreurs de l'API, partagée avec la page profil |
| Menu | « Mes comptes », visible pour les clients seulement |

## 3. Comment ça marche

```mermaid
sequenceDiagram
    actor C as Client
    participant P as Page
    participant B as Backend
    participant PP as Presse-papiers
    C->>P: Copier le RIB
    P->>B: GET /accounts/{id}/rib (consultation auditée)
    P->>PP: écriture lancée tout de suite, texte à venir
    B-->>P: RIB complet
    P-->>PP: texte du RIB
    P-->>C: « RIB copié », sans afficher l'IBAN complet
```

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Montants | Chaînes de bout en bout | Conversion en `number` | Un `number` perd des centimes sur les grands montants |
| Copie du RIB | Écriture lancée pendant le clic | Attendre la réponse du serveur | Safari refuse la copie en dehors du clic |
| RIB complet | Demandé au clic seulement | Chargé avec la page | Chaque consultation est auditée |
| Barre de progression | Calculée par le navigateur (`<progress>`) | Pourcentage calculé dans le code | Pas de calcul sur les montants côté web |
| Compte courant pas encore ouvert | Message et bouton « Actualiser » | Liste vide | L'ouverture est asynchrone |

## 5. Problèmes trouvés en relecture

- **Un nom de pocket redevenu libre restait refusé.** L'erreur « nom déjà pris » était attachée au champ et bloquait l'envoi, même après la clôture de l'autre pocket. C'est maintenant un message général, et un test couvre ce cas.
- **Un accès refusé proposait de réessayer.** Un client suspendu, ou un utilisateur qui n'est pas client, voit maintenant une explication.

## 6. Dette restante de SPEC-003

| Point | Quand |
|---|---|
| Renommer un compte ou une pocket : possible par l'API, sans écran | À décider |
| Pages jamais essayées dans un navigateur, en particulier la copie du RIB dans Safari | À faire |
| Un crédit peut arriver pendant la clôture d'une pocket | SPEC-004 |
| Comptes ouverts avec le bouchon, absents du vrai ledger | Recréer la base locale avec SPEC-004 |
| Affichage d'un IBAN à un autre client | Avant SPEC-005 |
| Événement en échec rejoué seulement au redémarrage | À planifier |
| Temps de démarrage non remesuré, déjà proche de la limite de 15 s | À traiter |

## 7. Par où commencer la lecture du code

1. [`account-detail.ts`](../../web/src/app/features/accounts/account-detail.ts) : copie du RIB, clôture, messages.
2. [`pocket-form.ts`](../../web/src/app/features/accounts/pocket-form.ts) : validation et erreurs du serveur.
3. [`money.pipe.ts`](../../web/src/app/shared/money.pipe.ts) : l'affichage des montants.
4. [`accounts.spec.ts`](../../web/src/app/features/accounts/accounts.spec.ts) : le comportement attendu.
