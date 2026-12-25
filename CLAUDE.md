# CLAUDE.md — NovaBank (projet ebank)

Ce fichier est lu par Claude Code à chaque session. Il définit les règles du projet.
**En cas de conflit entre une spec et ce fichier, ce fichier gagne. Demande avant de dévier.**

## 1. Contexte

Application e-banking d'apprentissage et de portfolio. Objectifs : architecture propre, rigueur bancaire,
ingénierie IA (RAG, agent, evals, MCP, sécurité IA).
Développeur unique, laptop Debian 12, **12 Go de RAM** : chaque service lancé doit être justifié.

## 2. Stack

| Couche | Techno |
|---|---|
| Backend | Java 25, Spring Boot 4.2, Spring Modulith, Spring AI 2.0, Maven (`./mvnw`) |
| Web | Angular 22 (standalone, signals, zoneless), Vitest |
| Données | PostgreSQL 17 + pgvector, Flyway, Redis 8 |
| Auth | Keycloak (OIDC). Web = **BFF** (le backend fait `oauth2Login`, cookie de session `HttpOnly`, session dans Redis). Mobile / MCP = resource server JWT + PKCE |
| Stockage objet | API S3 (SeaweedFS en local) |
| Observabilité | OpenTelemetry → Grafana LGTM |
| CI | GitHub Actions. CD = ArgoCD sur K3s (phase finale) |

## 3. Structure du repo

```
ebank/
├── backend/            # monolithe modulaire Spring Boot (+ BFF)
├── web/                # Angular
├── infra/              # postgres init, keycloak realm, helm, argocd
├── docs/specs/         # specs (source de vérité fonctionnelle)
├── docs/adr/           # décisions d'architecture
└── compose.yaml        # environnement local (profils : core, obs, storage, events, rtc)
```

### Backend : package-by-feature, hexagonal léger

```
com.novabank
├── shared/            # Money, erreurs, types communs (kernel partagé, minimal)
├── customers/  accounts/  ledger/  payments/  transactions/  cards/
├── conversations/  ai/  notifications/  documents/  analytics/  audit/
│   ├── package-info.java   # @ApplicationModule
│   ├── api/                # controllers + DTOs + interfaces publiques du module (seul package exposé)
│   ├── application/        # use cases (services transactionnels)
│   ├── domain/             # entités, value objects, règles métier — aucune dépendance Spring si possible
│   └── infrastructure/     # JPA, clients HTTP, messaging
```

**Règles vérifiées par ArchUnit + `ApplicationModules.verify()` (le build échoue sinon) :**
- Un module n'importe **jamais** le `domain`, `application` ou `infrastructure` d'un autre module.
- Communication inter-modules : interface publique dans `api/` **ou** événement (`ApplicationEventPublisher` + `@ApplicationModuleListener`).
- `domain` ne dépend ni de `infrastructure` ni de `api`.
- Pas de cycle entre modules.

## 4. Règles bancaires NON NÉGOCIABLES

1. **Montants** : `BigDecimal` (scale 2, `RoundingMode.HALF_EVEN`) encapsulé dans le value object `Money(amount, currency)`. Jamais `double`/`float`. En base : `NUMERIC(19,4)` + `CHAR(3)`.
2. **Ledger** : écritures **immuables** en double entrée (somme des postings = 0). On ne fait jamais d'`UPDATE` ni de `DELETE` sur une écriture : on passe une écriture inverse.
3. **Idempotence** : tout endpoint qui crée un mouvement d'argent exige l'en-tête `Idempotency-Key` (UUID).
4. **Rien n'est supprimé** : cartes, comptes, bénéficiaires → statuts (`BLOCKED`, `CLOSED`…), jamais `DELETE`.
5. **Audit** : toute action sensible (humaine ou IA) publie un événement consommé par le module `audit`.
6. **Pas de vrai numéro de carte** stocké : token + 4 derniers chiffres seulement.
7. **Données personnelles** : ne jamais logger IBAN complet, email, téléphone, token. Masquer (`FR76 **** **** 1234`).
8. **L'IA ne déplace jamais d'argent.** Un outil IA peut *préparer* une opération (`PENDING`). L'exécution exige une confirmation humaine + MFA.
9. **Sécurité des outils IA** : l'identité du client vient **toujours** du `SecurityContext`, jamais d'un argument fourni par le LLM.

## 5. 🧠 Zones réservées au développeur humain

Ces parties sont écrites par le développeur pour apprendre. Claude **n'écrit pas le code de production** ici,
il peut seulement : écrire des tests, relire, expliquer, proposer.
- `ledger/domain/**` et `ledger/application/**`
- `payments/application/**` (logique de virement)
- `ai/agent/**` (boucle de l'agent et définition des tools)
- `ai/evals/**` (jeux de données d'évaluation)

Si une spec demande de modifier ces zones, **arrête-toi et demande**.

## 6. Conventions de code

- Java : records pour DTOs et value objects ; constructeurs injectés (pas de `@Autowired` sur champs) ; `Optional` seulement en retour.
- Erreurs API : `ProblemDetail` (RFC 9457) via un `@RestControllerAdvice` global ; codes d'erreur métier stables (`INSUFFICIENT_FUNDS`, `LIMIT_EXCEEDED`…).
- API : préfixe `/api/v1`, JSON camelCase, pagination `page/size`, dates ISO-8601 UTC (`Instant`).
- **API-first** : le contrat OpenAPI de la spec fait foi ; springdoc doit le refléter.
- Angular : composants standalone, signals, `inject()`, un dossier par feature (`web/src/app/features/<feature>`), pas de logique métier dans les composants.
- Nommage en **anglais** dans le code ; docs et specs en français.

## 7. Base de données

- Une base `ebank`, **un schéma PostgreSQL par module** (`customers`, `accounts`, `ledger`…).
- Un seul historique Flyway : `backend/src/main/resources/db/migration`.
- Nom : `V{yyyyMMddHHmm}__{module}_{description}.sql` (horodatage = pas de conflit entre branches).
- **Ne jamais modifier une migration déjà mergée** dans `develop`. Créer une nouvelle migration.
- Aucune clé étrangère entre schémas de modules différents (préparation de l'extraction en microservices) : référencer par ID.

## 8. Tests (obligatoires pour chaque spec)

| Type | Outil | Où |
|---|---|---|
| Unitaires domaine | JUnit 5 + AssertJ | `domain/` — sans Spring |
| Intégration | `@SpringBootTest` / `@ApplicationModuleTest` + **Testcontainers** (Postgres, Redis) | par module |
| Architecture | ArchUnit + Spring Modulith | `ArchitectureTest` |
| API | MockMvc / `RestTestClient` | controllers |
| Web | Vitest | `*.spec.ts` |

- Chaque critère d'acceptation (Given/When/Then) de la spec = **au moins un test** nommé d'après lui.
- Pas de mock de la base : Testcontainers.

## 9. Commandes

```bash
docker compose --profile core up -d          # postgres, redis, keycloak, mailpit
docker compose --profile core --profile obs up -d   # + observabilité
cd backend && ./mvnw spring-boot:run         # backend sur :8080
cd backend && ./mvnw verify                  # tests + ArchUnit (doit passer avant toute PR)
cd web && npm start                          # Angular sur :4200 (proxy vers :8080)
cd web && npx ng test --watch=false          # tests web
```

## 10. Workflow Git (spec-driven)

1. Une spec `docs/specs/SPEC-XXX-*.md` en statut **Ready**.
2. `git checkout develop && git pull && git checkout -b feature/SPEC-XXX-<slug>`
3. Planifier → implémenter → tester → `./mvnw verify` + tests web au vert → relecture locale (`spec-reviewer`), points bloquants corrigés.
4. Commits **Conventional Commits** : `feat(accounts): create pocket (SPEC-003)`.
5. Mettre la spec en statut **In Review**, cocher les critères faits.
6. `git push -u origin HEAD` puis `gh pr create --base develop`.
7. Merger la PR dans `develop` en **squash**, seulement si la CI est verte, la relecture sans point bloquant et aucune question en attente.
8. Après le merge, écrire la synthèse `docs/syntheses/SPEC-XXX-*.md` (livré, décisions retenues et écartées, problèmes, dette, diagrammes si utiles). Elle part avec la PR suivante, ou dans une petite PR `docs` s'il n'y en a pas.
9. **Ne jamais pousser directement sur `master`, `develop` ou `arch/*`. Ne jamais merger vers `master` ou `arch/*`. Pas de `--force`.**

PR : une spec = une PR, idéalement < 400 lignes. Si plus, proposer de découper la spec.

## 11. Quand demander plutôt que deviner

- Spec ambiguë ou contradictoire avec ce fichier.
- Besoin d'une nouvelle dépendance Maven/npm ou d'un nouveau service dans `compose.yaml` (RAM !).
- Changement d'un contrat d'API ou d'un événement déjà mergé.
- Toute zone de la section 5.
