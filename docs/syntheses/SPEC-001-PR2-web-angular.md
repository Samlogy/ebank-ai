# Synthèse — SPEC-001, PR 2/3 : web Angular

| | |
|---|---|
| PR | [#2](https://github.com/Samlogy/ebank-ai/pull/2), mergée (squash) dans `develop` le 25/12/2026 |
| Spec | [SPEC-001](../specs/SPEC-001-project-setup.md) |
| ADR appliqué | [0004](../adr/0004-bff-authentication.md) (BFF) |
| Taille | 37 fichiers, dont `package-lock.json` (l'essentiel des lignes) |
| Tests | 19 tests web au vert, plus un parcours réel dans Firefox |

## 1. En bref

Un client se connecte depuis `http://localhost:4200`, voit « Bonjour alice » et se déconnecte. Le navigateur ne détient qu'un cookie de session. L'objectif principal de SPEC-001 est atteint.

La PR ajoute aussi le process de livraison : relecture locale, squash and merge, puis synthèse.

## 2. Ce qui a été livré

| Élément | Rôle |
|---|---|
| `AuthService` | État de l'utilisateur (signals), connexion, déconnexion |
| `authInterceptor` | Relance le login quand une session a expiré (`401`) |
| `authGuard` | Protège `/dashboard` |
| `BrowserNavigation` | Isole les sorties de l'application, pour les tests |
| Pages `home` et `dashboard` | Accueil public et espace connecté |
| `proxy.conf.json` | Envoie `/api`, `/oauth2`, `/login` et `/logout` au backend |

## 3. Que se passe-t-il à l'ouverture d'une page ?

```mermaid
flowchart TD
    A["Ouverture de l'application"] --> B["GET /api/v1/me"]
    B -- "200" --> C["Utilisateur connecté"]
    B -- "401" --> D["Visiteur anonyme"]
    B -- "autre erreur ou plus de 5 s" --> E["Service indisponible"]
    C --> F["/dashboard : Bonjour alice"]
    D --> G["/ : accueil"]
    D --> H["/dashboard : redirection vers Keycloak"]
    E --> I["Retour à l'accueil avec un message,<br/>sans relancer le login"]
```

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Chargement de l'utilisateur | Une fois, avant l'affichage | Dans chaque page | Le guard répond tout de suite, sans écran intermédiaire |
| Erreur de `/me` | Seul le `401` signifie « anonyme » | Toute erreur signifie « anonyme » | Évite une boucle de connexion si le backend est en panne |
| Attente maximale de `/me` | 5 secondes | Aucune limite | Évite une page blanche si le backend ne répond pas |
| `401` sur `/me` | Pas de redirection | Redirection systématique | L'accueil doit rester public |
| Déconnexion | Appel XHR, puis navigation vers l'URL reçue | Formulaire HTML | Permet d'afficher une erreur sans quitter la page |
| État | Signals d'Angular | Librairie de state management | Un seul état partagé pour l'instant |
| Interface | HTML et SCSS simples | Librairie UI | Demandé par la spec |
| `@angular/forms` | Retiré | Gardé par défaut | Aucun formulaire dans l'application |

## 5. Problème trouvé en relecture

**Risque de boucle de connexion.** Toute erreur de `/me` était d'abord traitée comme « non connecté ». Avec un backend en erreur 500 et une session Keycloak active, l'utilisateur aurait tourné entre `/dashboard` et Keycloak. Les deux cas sont maintenant séparés et testés.

La relecture a aussi montré qu'aucun test ne couvrait la vraie configuration de l'application. `app.config.spec.ts` le fait désormais.

## 6. Écarts et dette

| Point | Quand |
|---|---|
| Le parcours dans Firefox a été fait avec un script jetable, absent du dépôt et de la CI | Quand des tests de bout en bout seront ajoutés (Playwright est prévu au README) |
| Après connexion, retour toujours sur `/dashboard` | Dès la deuxième page protégée |
| La CI ne vérifie pas le formatage (Prettier) | À décider |
| ID token visible au logout | Consigné dans l'[ADR-0004](../adr/0004-bff-authentication.md) |

## 7. Par où commencer la lecture du code

1. [`auth.service.ts`](../../web/src/app/core/auth/auth.service.ts) : l'état et les trois issues de `/me`.
2. [`app.config.ts`](../../web/src/app/app.config.ts) : l'assemblage.
3. [`app.config.spec.ts`](../../web/src/app/app.config.spec.ts) : le comportement attendu.
