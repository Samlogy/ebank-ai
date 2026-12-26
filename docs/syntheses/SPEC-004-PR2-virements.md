# Synthèse — SPEC-004, PR 2/3 : virements

| | |
|---|---|
| PR | [#13](https://github.com/Samlogy/ebank-ai/pull/13), mergée (squash) dans `develop` le 26/12/2026 |
| Spec | [SPEC-004](../specs/SPEC-004-ledger-transfers.md), il reste les pages web (PR 3) |
| ADR lié | [0012](../adr/0012-pessimistic-ledger-locking.md) (verrouillage du ledger) |

## 1. En bref

Un client peut virer de l'argent vers un autre compte NovaBank, et entre son compte et ses pockets. Un double clic ne débite qu'une fois. Au-delà de 500 €, un code OTP est exigé.

Il n'y a pas encore d'écran : c'est l'objet de la PR 3. Aucun compte n'est approvisionné en dehors des tests, les données de démonstration arrivent avec SPEC-005.

**À faire après le merge :** recréer la base locale. Le realm Keycloak n'est importé que dans une base vide, et l'ancien ne sait pas demander un OTP.

## 2. Ce qui a été livré

| Domaine | Contenu |
|---|---|
| `payments` | Créer, consulter et confirmer un virement ; idempotence ; plafond ; expiration |
| `accounts` | `AccountDirectory` : comptes et pockets utilisables par les virements |
| Keycloak | Flux « mot de passe, puis OTP à la demande » ; « mot de passe oublié » ne touche pas à l'OTP |
| Connexion web | `?step_up=true` demande un OTP, `return_to` ramène sur la page du virement |
| `audit` | `TransferExecuted`, `TransferRejected`, `TransferPendingSca`, `TransferExpired`, `TransferRefused`, sans IBAN ni libellé |

## 3. Comment ça marche

```mermaid
stateDiagram-v2
    [*] --> EXECUTED: 500 € au plus, ou OTP déjà saisi
    [*] --> REJECTED: solde insuffisant
    [*] --> PENDING_SCA: plus de 500 € sans OTP
    PENDING_SCA --> EXECUTED: confirmé avec OTP
    PENDING_SCA --> REJECTED: solde, plafond ou l'un des comptes a changé entre-temps
    PENDING_SCA --> EXPIRED: 10 minutes sans confirmation
```

| Situation | Réponse |
|---|---|
| Virement exécuté, ou refusé faute de solde | `201`, avec le statut |
| OTP nécessaire | `401 STEP_UP_REQUIRED`, avec l'identifiant du virement |
| Même clé d'idempotence, même demande | Même réponse, sans nouveau débit |
| Même clé, autre demande | `422 IDEMPOTENCY_KEY_REUSED` |
| Plus de 2 000 € sur 24 h | `422 DAILY_LIMIT_EXCEEDED` |
| IBAN inconnu | `422 BENEFICIARY_NOT_FOUND` |

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Demandes simultanées d'un client | Une file d'attente par client | Un contrôle séparé pour chaque règle | Un seul verrou protège l'idempotence, le plafond et la clôture des pockets |
| Virement refusé faute de solde | Enregistré dans une seconde transaction | La même transaction | Le refus du ledger annule la première |
| Durée de l'authentification OTP | Toute la session web | Un OTP par virement | C'est ce que demande la spec |
| Compte bénéficiaire bloqué | Crédité normalement | Refusé | Le refus révélerait le blocage à un tiers |
| Clé d'idempotence à la confirmation | Exigée, mais un `401` n'est pas mémorisé | Mémoriser toutes les réponses | La même clé doit resservir après la saisie du code |
| Retour après l'OTP | Chemin interne seulement | N'importe quelle adresse | Une adresse externe permettrait un hameçonnage |

## 5. Vérifications

- **Concurrence :** 50 virements de 10 € sur un solde de 100 € donnent 10 exécutés et 40 refusés, et un solde de 0 €.
- **Clôture d'une pocket pendant un virement :** la dette de SPEC-003 est réglée. L'un des deux est toujours refusé.
- **OTP :** essayé sur un vrai Keycloak jetable, avec enrôlement puis nouvelle demande.
- **Parcours complet par script HTTP**, avant les corrections de la relecture : un virement de 600 € donne `401`, puis OTP, retour et exécution. Il n'a pas été essayé dans un navigateur.
- **Mot de passe oublié :** avec le flux fourni par Keycloak, le lien reçu par mail proposait un nouvel OTP. Avec le nôtre, il ne propose que le mot de passe.

### Relecture

Aucun point bloquant. Corrigé ensuite :

- le bénéficiaire est revérifié à la confirmation, et son nom ou son IBAN masqué est affiché ;
- les refus et les expirations sont audités ;
- `Idempotency-Key` est exigée à la confirmation ;
- « mot de passe oublié » ne permet plus de remplacer l'OTP.

## 6. Écarts et dette

| Point | Quand |
|---|---|
| Un OTP saisi vaut pour tous les virements de la session | À décider |
| Le seuil OTP porte sur chaque virement : 4 × 500 € passent sans code | À décider (AC-10 est respecté à la lettre) |
| Pas de délai maximal d'attente du verrou client : beaucoup de demandes simultanées d'un même client peuvent occuper les connexions à la base | À décider |
| Un client qui perd son application OTP doit passer par un administrateur | À décider |
| Aucun solde de démonstration | SPEC-005 |
| Premier enrôlement OTP protégé par le seul mot de passe | À décider |
| Un refus `4xx` n'est pas mémorisé par la clé d'idempotence | Accepté : aucun argent n'a bougé |

## 7. Critères d'acceptation

| Critère | État |
|---|---|
| AC-1 à AC-13 | ✅ Faits (PR 1 et 2) |
| AC-14 pages web | ⬜ PR 3 |

## 8. Par où commencer la lecture du code

1. [`TransferService`](../../backend/src/main/java/com/novabank/payments/application/TransferService.java) : l'ordre des contrôles.
2. [`Transfer`](../../backend/src/main/java/com/novabank/payments/domain/Transfer.java) et [`TransferStatus`](../../backend/src/main/java/com/novabank/payments/domain/TransferStatus.java) : le cycle de vie.
3. [`StepUpLogin`](../../backend/src/main/java/com/novabank/shared/infrastructure/security/StepUpLogin.java) : la demande d'OTP.
4. [`TransfersIntegrationTest`](../../backend/src/test/java/com/novabank/payments/TransfersIntegrationTest.java) : le comportement attendu, critère par critère.
