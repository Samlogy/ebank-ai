# Synthèse — SPEC-001, PR 1/3 : backend et Keycloak

| | |
|---|---|
| PR | [#1](https://github.com/Samlogy/ebank-ai/pull/1), mergée dans `develop` le 25/12/2026 |
| Spec | [SPEC-001](../specs/SPEC-001-project-setup.md), toujours *In Progress* |
| ADR appliqués | [0001](../adr/0001-modular-monolith-first.md) (monolithe modulaire), [0004](../adr/0004-bff-authentication.md) (BFF) |
| Taille | 103 fichiers, dont 65 `package-info.java` |
| Tests | 63 au vert, en local et en CI |

## 1. En bref

Le backend démarre, un utilisateur Keycloak peut s'y connecter et se déconnecter, et le build échoue si un module accède aux classes internes d'un autre. L'authentification accepte deux types de clients : le web par cookie de session, le mobile et MCP par JWT.

Il reste deux PR pour terminer la spec : le web Angular, puis l'observabilité et la documentation.

## 2. Ce qui a été livré

| Domaine | Contenu |
|---|---|
| Socle | Spring Boot 4.2.1, Java 25, 13 modules, un schéma PostgreSQL par module métier (12) |
| Noyau partagé | `Money` (2 décimales, `HALF_EVEN`), `BusinessException`, erreurs en `ProblemDetail` avec un `code` stable |
| Sécurité | Deux chaînes de filtres, CSRF, rôles Keycloak, `GET /api/v1/me` |
| Keycloak | Realm `ebank`, clients `ebank-bff` et `ebank-mobile`, comptes de test |
| Garde-fous | Règles ArchUnit et Spring Modulith exécutées par `./mvnw verify` |

## 3. Architecture de l'authentification

### Deux chaînes de sécurité

```mermaid
flowchart TD
    R["Requête HTTP"] --> Q{"/api/** avec en-tête<br/>Authorization: Bearer ?"}
    Q -- oui --> J["Chaîne 1 : resource server<br/>sans session ni CSRF"]
    Q -- non --> B["Chaîne 2 : BFF<br/>session Redis + CSRF"]
    J --> V{"Signature, issuer, audience<br/>et expiration valides ?"}
    V -- non --> E1["401"]
    V -- oui --> C["Controller"]
    B --> S{"Session valide ?"}
    S -- "non, sur /api/**" --> E2["401 sans redirection"]
    S -- oui --> X{"Écriture sans<br/>jeton CSRF ?"}
    X -- oui --> E3["403"]
    X -- non --> C
```

Vue simplifiée : dans Spring Security, le contrôle CSRF passe avant celui de la session.

### Connexion et déconnexion web

```mermaid
sequenceDiagram
    actor U as Navigateur
    participant B as Backend (BFF)
    participant R as Redis
    participant K as Keycloak
    U->>B: GET /oauth2/authorization/keycloak
    B-->>U: redirection vers Keycloak (PKCE S256)
    U->>K: identifiants
    K-->>U: redirection vers le backend avec un code
    U->>B: GET /login/oauth2/code/keycloak
    B->>K: échange du code contre les tokens
    B->>R: session et tokens
    B-->>U: cookie SESSION (HttpOnly, SameSite=Lax)
    Note over U,K: Déconnexion
    U->>B: POST /logout avec le jeton CSRF
    B->>R: suppression de la session
    B-->>U: 202 + Location (URL de logout Keycloak)
    U->>K: navigation vers cette URL
    K-->>U: retour sur l'accueil
```

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Découpage | Trois PR | Une seule PR | Relecture plus simple |
| `Money` | Dans `shared/api` | `shared/domain` | Seul `api` est importable par les autres modules |
| Connexion à Keycloak | Découverte OIDC à la première utilisation | Découverte au démarrage | Le backend démarre même si Keycloak est lent ou absent |
| Stockage des tokens | Session Redis | Mémoire du processus (défaut de Spring) | Ils disparaissent avec la session et survivent à un redémarrage |
| Réponse au logout | `202` + `Location` | `302` | Un appel XHR ne peut pas suivre une redirection vers Keycloak |
| ID token au logout | Présent dans l'URL Keycloak | Le retirer | Évite une page de confirmation à chaque déconnexion (voir §6) |
| Adresse de retour OIDC | Fixe, sur `localhost:8080` | Déduite de l'en-tête `Host` | Le proxy Angular enverrait `localhost:4200`, refusé par Keycloak |
| JWT mobile | Audience `ebank-api` exigée | Issuer seul | Un token émis pour un autre usage est refusé |
| Test de validation des JWT | Émetteur OIDC local et vrai décodeur | Décodeur simulé | Un simulacre resterait vert si le contrôle d'audience disparaissait |
| Registre d'événements Modulith | Non ajouté | `spring-modulith-starter-jpa` | Aucun événement dans cette spec |
| Tests d'intégration | PostgreSQL et Redis | Ajouter Grafana | Économie de RAM |
| Projet Compose | `novabank` | `ebank` | D'anciens volumes `ebank_*` existaient sur le poste |

## 5. Problèmes rencontrés

**Le backend ne démarrait pas alors que tous les tests passaient.** `SecurityConfiguration` avait besoin de Spring MVC, qui avait besoin d'un bean déclaré dans cette même classe. Le faux Keycloak des tests masquait le cycle ; seul un lancement réel l'a révélé.

- *Correction :* les beans OIDC sont dans une classe séparée, `OidcClientConfiguration`.
- *Protection :* `ApplicationStartupTest` démarre l'application sans simulation.

**Le cookie de session semblait ne pas être `HttpOnly`.** Avec un serveur simulé, Spring Boot ignore les réglages `server.servlet.session.cookie.*`. Le test tourne maintenant sur un vrai serveur embarqué.

**Leçon :** un simulacre peut cacher précisément ce que l'on veut vérifier. Pour la sécurité, il faut aussi un parcours réel.

## 6. Écarts et dette

| Point | Impact | Quand |
|---|---|---|
| L'ID token est renvoyé au logout dans l'en-tête `Location`, lisible par JavaScript, puis passe dans l'URL Keycloak | Écart avec AC-3 (« aucun token visible »). Ce token n'est pas accepté par l'API | Consigné dans l'[ADR-0004](../adr/0004-bff-authentication.md) |
| `/actuator/prometheus` réservé au rôle `ADMIN` | Aucun en local : les métriques sont poussées en OTLP (PR 3). À revoir si un outil doit les collecter | SPEC-019 |
| Comptes de test inclus dans le realm | À exclure hors du poste de développement | SPEC-019 |
| Secret du BFF avec une valeur de dev par défaut | L'application démarre même si le secret n'est pas fourni | SPEC-019 |
| Appel avec JWT quand Keycloak est indisponible | Réponse non testée | À planifier |
| Démarrage mesuré à 14,6 s | Très proche de la limite de 15 s | À surveiller |

## 7. Critères d'acceptation

| Critère | État |
|---|---|
| AC-1 santé, AC-2 401, AC-5 CSRF, AC-6 JWT, AC-7 architecture, AC-9 Swagger | ✅ Faits |
| AC-3 connexion, AC-4 déconnexion | 🟡 Backend validé avec un vrai Keycloak, écran web à faire (PR 2) |
| AC-8 CI | 🟡 Backend au vert, web à faire (PR 2) |
| AC-10 traces | ⬜ PR 3 |

## 8. Par où commencer la lecture du code

1. [`SecurityConfiguration`](../../backend/src/main/java/com/novabank/shared/infrastructure/security/SecurityConfiguration.java) : les deux chaînes et le logout.
2. [`OidcClientConfiguration`](../../backend/src/main/java/com/novabank/shared/infrastructure/security/OidcClientConfiguration.java) : le lien avec Keycloak et les rôles.
3. [`SecurityIntegrationTest`](../../backend/src/test/java/com/novabank/SecurityIntegrationTest.java) : le comportement attendu, critère par critère.
4. [`ArchitectureTest`](../../backend/src/test/java/com/novabank/ArchitectureTest.java) : les règles entre modules.
