# Synthèse — SPEC-002, PR 1/2 : profil client, backend

| | |
|---|---|
| PR | [#5](https://github.com/Samlogy/ebank-ai/pull/5), mergée (squash) dans `develop` le 25/12/2026 |
| Spec | [SPEC-002](../specs/SPEC-002-customer-profile.md), le web arrive avec la PR 2 |
| ADR appliqué | [0004](../adr/0004-bff-authentication.md) (BFF) |
| Taille | 39 fichiers, environ 1 400 lignes dont 550 de tests |
| Tests | 107 au vert, plus un parcours réel avec Keycloak |

## 1. En bref

Un client qui se connecte pour la première fois obtient automatiquement un profil. Il peut le lire et modifier son téléphone et son adresse. Chaque création ou modification laisse une trace dans un journal d'audit que la base refuse de modifier.

C'est aussi la première fois que deux modules communiquent par événements : `customers` publie, `audit` écoute.

## 2. Ce qui a été livré

| Domaine | Contenu |
|---|---|
| `customers` | Création du profil au premier appel, `GET` et `PATCH /api/v1/customers/me`, `@CurrentCustomer` |
| `audit` | Table `audit_event` en insertion seule, alimentée par les événements |
| `shared` | `Masking`, détail des erreurs par champ, `409` en cas de modification simultanée |
| Événements | `CustomerRegistered`, `CustomerProfileUpdated`, registre JDBC de Spring Modulith |
| Base | Trois migrations : client, audit, registre d'événements |

## 3. Comment ça marche

```mermaid
sequenceDiagram
    actor U as Client
    participant I as Intercepteur /api/**
    participant C as customers
    participant DB as PostgreSQL
    participant A as audit
    U->>I: premier appel (session ou JWT)
    I->>C: identité lue dans le token
    C->>DB: INSERT … ON CONFLICT DO NOTHING
    C->>DB: événement CustomerRegistered (même transaction)
    C-->>I: client, statut vérifié
    I-->>U: réponse de la route appelée
    DB-->>A: après validation, en asynchrone
    A->>DB: ligne d'audit + retrait de l'événement du registre
```

| Situation | Réponse |
|---|---|
| Utilisateur sans le rôle `CUSTOMER` | Pas de profil, `403` sur `/customers/me` |
| Client suspendu ou clôturé | `403 CUSTOMER_NOT_ACTIVE`, sauf `GET /me` et `GET /customers/me` |
| Champ invalide | `400 VALIDATION_ERROR` avec `errors[]` |
| Champ non modifiable (`email`, `status`…) | `400 FIELD_NOT_EDITABLE` |

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Qui a un profil | Rôle `CUSTOMER` seul | Tout utilisateur Keycloak | Un conseiller serait devenu client, puis aurait eu un compte avec SPEC-003 |
| Création simultanée | `ON CONFLICT DO NOTHING` | Attraper l'erreur d'unicité | Ni transaction annulée, ni erreur dans les journaux |
| Point d'entrée | Intercepteur Spring MVC | Filtre de sécurité | Reste dans `customers`, sans dépendance de `shared` vers un module métier |
| Identité dans les controllers | `@CurrentCustomer UUID` | ID en paramètre | L'appelant ne peut pas viser un autre client |
| Champs non modifiables | Refusés (`400`) | Ignorés | Une erreur visible vaut mieux qu'un faux succès |
| Règle « client actif » | Dans `Customer` et dans l'intercepteur | Intercepteur seul | Vaut aussi pour un futur appel hors HTTP, comme un outil IA |
| Audit non modifiable | Trigger PostgreSQL | Convention dans le code | Protège aussi d'une erreur de code |
| Registre d'événements | Lignes supprimées une fois traitées | Tout conserver | La trace durable est déjà dans l'audit |
| `Masking` | `shared.api` | `shared.logging`, prévu par la spec | Seul `api` est exposé (CLAUDE.md §3) |

## 5. Problèmes rencontrés

**PostgreSQL recopiait les données personnelles dans ses erreurs.** Quand une contrainte échoue, le message contient la ligne refusée, email compris, et il finit dans les journaux.

- *Correction :* `logServerErrorDetail: false` sur la connexion.
- *Protection :* un test, dont on a vérifié qu'il échoue sans ce réglage.

**Deux tests ne prouvaient rien.** La relecture a montré que celui du registre d'événements passait aussi avec un registre jamais utilisé, et que le `409` n'était testé qu'avec une exception simulée. Ils provoquent maintenant une vraie panne et un vrai conflit.

## 6. Écarts et dette

| Point | Impact | Quand |
|---|---|---|
| Email et nom copiés à la création, jamais resynchronisés avec Keycloak | Le profil peut afficher un ancien email | À décider |
| Événement d'audit en échec rejoué seulement au redémarrage | Trace absente jusque-là | À planifier |
| Démarrage mesuré à 15,9 s puis 14,6 s | La limite de 15 s de SPEC-001 n'est plus tenue à coup sûr | À traiter avant d'ajouter d'autres modules |
| PR de 1 400 lignes | Au-dessus des 400 visées | Découper plus finement SPEC-003 |

## 7. Critères d'acceptation

| Critère | État |
|---|---|
| AC-1 création, AC-2 lecture, AC-3 modification, AC-4 validation, AC-5 champs protégés, AC-6 pas d'ID client, AC-7 journaux | ✅ Faits |
| AC-8 page `/profile` | ⬜ PR 2 |

## 8. Par où commencer la lecture du code

1. [`CurrentCustomerInterceptor`](../../backend/src/main/java/com/novabank/customers/infrastructure/CurrentCustomerInterceptor.java) : création du profil et contrôle du statut.
2. [`CustomerProvisioningService`](../../backend/src/main/java/com/novabank/customers/application/CustomerProvisioningService.java) : un seul profil, un seul événement.
3. [`CustomerAuditListener`](../../backend/src/main/java/com/novabank/audit/application/CustomerAuditListener.java) : la communication entre modules.
4. [`CustomerProfileIntegrationTest`](../../backend/src/test/java/com/novabank/customers/CustomerProfileIntegrationTest.java) : le comportement attendu, critère par critère.
