# SPEC-001 — Initialisation du projet (backend, web, auth BFF, CI)

| Champ | Valeur |
|---|---|
| Statut | In Review |
| Module(s) | socle (`shared`), tous les modules en squelette |
| Phase / semaine | Phase 1 / S1 |
| Implémenté par | Claude |
| Dépend de | — |
| ADR liés | 0001, 0004 |

## 1. Contexte et objectif
Poser le socle technique sur lequel toutes les specs suivantes s'appuieront : backend modulaire qui démarre,
authentification Keycloak via BFF, front Angular connecté, règles d'architecture qui cassent le build, CI verte.
**À la fin : je me connecte depuis `http://localhost:4200` avec un utilisateur Keycloak et je vois mon nom.**

## 2. User stories
- En tant que **développeur**, je veux lancer tout l'environnement en 2 commandes afin de commencer à coder immédiatement.
- En tant que **client**, je veux me connecter et me déconnecter de façon sécurisée.

## 3. Critères d'acceptation
- [x] **AC-1** — Given `docker compose --profile core up -d`, When je lance `./mvnw spring-boot:run`, Then `GET /actuator/health` renvoie `UP` (db + redis).
- [x] **AC-2** — Given un utilisateur non connecté, When il appelle `GET /api/v1/me`, Then il reçoit `401` (pas de redirection HTML pour `/api/**`).
- [x] **AC-3** — Given l'utilisateur `alice` (realm importé), When il se connecte via le web, Then `GET /api/v1/me` renvoie `{ "id", "username", "email", "roles": ["CUSTOMER"] }` et **aucun token n'est visible dans le navigateur** (seulement un cookie de session `HttpOnly`, `SameSite=Lax`).
  - *Écart accepté :* au logout uniquement, l'ID token transite par le navigateur (`id_token_hint`). Il n'est pas accepté par l'API. Voir [ADR-0004](../adr/0004-bff-authentication.md).
- [x] **AC-4** — Given une session active, When l'utilisateur clique « Se déconnecter », Then la session backend est invalidée **et** la session Keycloak aussi (RP-initiated logout).
- [x] **AC-5** — Given une requête `POST` sans en-tête CSRF valide, When elle arrive sur `/api/**`, Then elle est refusée (`403`).
- [x] **AC-6** — Given un JWT valide émis pour le client `ebank-mobile`, When il appelle `GET /api/v1/me` avec `Authorization: Bearer`, Then il reçoit `200` (mode resource server pour mobile/MCP).
- [x] **AC-7** — Given un module qui importe le package `domain` d'un autre module, When `./mvnw verify` tourne, Then le build échoue (test à démontrer puis retirer).
- [x] **AC-8** — Given une PR vers `develop`, When la CI GitHub Actions tourne, Then backend (`verify`) et web (tests + build) passent.
- [x] **AC-9** — Given le backend démarré, When j'ouvre `/swagger-ui.html`, Then la doc OpenAPI s'affiche.
- [x] **AC-10** — Given le profil `obs` lancé, When j'appelle `/api/v1/me`, Then une trace apparaît dans Grafana (Tempo).

## 4. Contrat API
```yaml
paths:
  /api/v1/me:
    get:
      summary: Identité de l'utilisateur connecté
      responses:
        "200":
          content:
            application/json:
              schema:
                type: object
                properties:
                  id:       { type: string, description: "subject Keycloak (sub)" }
                  username: { type: string }
                  email:    { type: string }
                  roles:    { type: array, items: { type: string, enum: [CUSTOMER, ADVISOR, ADMIN] } }
        "401": { description: Non authentifié }
```
Endpoints BFF fournis par Spring Security : `/oauth2/authorization/keycloak` (login), `POST /logout`.

## 5. Modèle de données
Aucune table métier. Migration `V…__shared_init_schemas.sql` qui crée les schémas :
`customers, accounts, ledger, payments, transactions, cards, conversations, ai, notifications, documents, analytics, audit`.
L'extension `vector` est déjà créée par `infra/postgres/init`.

## 6. Événements
Aucun.

## 7. Travail attendu

### 7.1 Backend (`backend/`)
- Générer via start.spring.io : **Java 25, Spring Boot 4.2.x, Maven**, groupe `com.novabank`, artefact `ebank`.
  Dépendances : Web (MVC), Security, OAuth2 Client, OAuth2 Resource Server, Data JPA, Flyway, PostgreSQL,
  Validation, Actuator, Spring Modulith, Data Redis, Spring Session (Redis), Docker Compose support,
  Testcontainers, OpenTelemetry. Ajouter `springdoc-openapi` (version compatible Boot 4) et `archunit-junit5`.
- Squelette des 13 modules (`shared` + ceux listés dans `CLAUDE.md` §3) : chacun avec `package-info.java` (`@ApplicationModule`) et les 4 sous-packages vides
  (`api`, `application`, `domain`, `infrastructure`).
- `shared` : value object `Money` (+ tests unitaires : addition, devises différentes → exception, arrondi HALF_EVEN, scale 2).
- `@RestControllerAdvice` global → `ProblemDetail` avec propriété `code`.
- **Sécurité, deux chaînes de filtres :**
  1. `/api/**` avec `Authorization: Bearer` → resource server JWT (stateless).
  2. Tout le reste → `oauth2Login` + session Redis + CSRF cookie (`CookieCsrfTokenRepository` lisible par Angular) ;
     les appels `/api/**` non authentifiés renvoient `401` (pas de redirection).
  Mapper les rôles realm Keycloak (`realm_access.roles`) en `ROLE_*`.
- `spring.docker.compose.file=../compose.yaml`, `spring.docker.compose.profiles.active=core`.
- Actuator : `health`, `info`, `prometheus` ; export OTLP vers `localhost:4318`.
- Tests : `ArchitectureTest` (Modulith `verify()` + règles ArchUnit du CLAUDE.md §3), test d'intégration sécurité (AC-2, AC-3 avec `oidcLogin()`, AC-5, AC-6 avec `jwt()`).

### 7.2 Keycloak (`infra/keycloak/ebank-realm.json`)
- Realm `ebank`, rôles `CUSTOMER`, `ADVISOR`, `ADMIN` (défaut : `CUSTOMER`).
- Client `ebank-bff` : confidentiel, Authorization Code + PKCE, redirect `http://localhost:8080/login/oauth2/code/keycloak`, post-logout `http://localhost:4200/`.
- Client `ebank-mobile` : public, PKCE `S256` obligatoire (pour plus tard).
- Utilisateurs de test : `alice` / `bob` (CUSTOMER), `carla` (ADVISOR). Mots de passe de dev documentés dans le README uniquement.
- Inscription en libre-service activée, vérification d'email via Mailpit (SMTP `mailpit:1025`).
- Préparer (sans l'imposer) l'OTP : flux « Browser » avec OTP conditionnel, utilisé plus tard pour le step-up (SPEC-004).

### 7.3 Web (`web/`)
- `ng new` Angular 22 : standalone, zoneless, SCSS, routing, **Vitest**.
- `proxy.conf.json` : `/api`, `/oauth2`, `/login`, `/logout` → `http://localhost:8080`.
- `AuthService` (signals) : `me()` via `GET /api/v1/me`, `login()` = redirection vers `/oauth2/authorization/keycloak`, `logout()` = `POST /logout` avec CSRF.
- Guard `authGuard`, page d'accueil publique, page `/dashboard` protégée qui affiche « Bonjour {username} ».
- Intercepteur : sur `401`, rediriger vers le login.
- Tests Vitest : `AuthService` et `authGuard`.

### 7.4 CI (`.github/workflows/ci.yml`)
Déjà fourni dans le kit : l'adapter si les chemins changent. Doit passer.

### 7.5 Documentation
- README : section « Démarrage rapide » à jour.
- Vérifier que `docs/adr/0001` et `0004` correspondent à ce qui a été fait.

## 8. Exigences non fonctionnelles
- Démarrage backend < 15 s sur le laptop.
- Heap backend : `-XX:MaxRAMPercentage=75`, l'app doit tourner avec 512 Mo.
- Aucun secret commité : `.env` ignoré, `.env.example` fourni.

## 9. UI
Minimaliste : en-tête avec bouton Connexion / Déconnexion, page dashboard vide. Pas de librairie UI pour l'instant.

## 10. Hors périmètre
Profil client (SPEC-002), MFA effective, Helm/K3s, mobile.

## 11. Notes pour l'implémentation
- Spring Boot 4 : modules autoconfigure séparés, Jackson 3, `RestTemplate` déprécié → `RestClient`.
- Le BFF et le resource server cohabitent : attention à l'ordre des `SecurityFilterChain` (`@Order` + `securityMatcher`).
- Testcontainers : utiliser `@ServiceConnection` ; image `pgvector/pgvector:pg17` pour coller au compose.
