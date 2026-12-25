# ADR-0004 — Authentification web via BFF, JWT pour mobile et MCP

- **Statut** : Accepté
- **Date** : 2026-12-19

## Contexte
SPA Angular, futur client mobile, futur serveur MCP. Keycloak comme fournisseur OIDC. Application bancaire : les tokens
dans le navigateur sont exposés au XSS.

## Options envisagées
1. **SPA publique + PKCE, tokens en mémoire du navigateur** — simple, mais tokens accessibles à tout script injecté.
2. **BFF** : le backend est le client OIDC confidentiel (Authorization Code + PKCE), garde les tokens côté serveur, le navigateur n'a qu'un cookie de session `HttpOnly`.
3. **BFF séparé (Spring Cloud Gateway)** — plus « propre », mais un processus et ~500 Mo de RAM de plus.

## Décision
Option 2, **intégrée au monolithe** en phase 1 (sessions dans Redis via Spring Session).
Les clients non-navigateur (mobile, MCP, tests) utilisent le même backend en **resource server JWT**.
Le BFF pourra être extrait en gateway en phase 2.

## Conséquences
- ✅ Aucun token dans le navigateur ; protection CSRF via cookie + en-tête.
- ✅ Step-up MFA géré côté serveur (`acr`).
- ⚠️ Deux `SecurityFilterChain` à ordonner correctement.
- ⚠️ Sessions : Redis devient nécessaire en dev (déjà dans le profil `core`).

## Précision du 2026-12-25 (SPEC-001) : l'ID token au logout
Exception à « aucun token dans le navigateur ». Pour fermer la session Keycloak, `POST /logout` renvoie dans `Location`
une URL qui contient l'ID token (`id_token_hint`). Il est donc lisible par JavaScript à ce moment-là, puis visible dans l'URL.

- **Accepté**, car ce jeton n'ouvre pas l'API (audience `ebank-api` absente) ; il expose l'identité : nom, email, rôles.
- **Écarté** : ne pas l'envoyer. Keycloak afficherait une page de confirmation à chaque déconnexion.
- Les access et refresh tokens restent côté serveur, dans la session Redis.
