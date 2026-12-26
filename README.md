# 🏦 NovaBank

> Application e-banking d'apprentissage et de portfolio : **architecture évolutive**, **rigueur bancaire** et **ingénierie IA**.
> Banque fictive, aucune donnée réelle.

---

## 1. En bref

NovaBank permet à un client de gérer ses comptes et ses pockets, de faire des virements, de piloter ses cartes
et de discuter en temps réel avec un **assistant IA** qui peut passer la main à un **conseiller humain** (chat, puis appel audio/vidéo).

Le projet évolue en trois architectures, chacune figée dans sa propre branche :

```mermaid
flowchart LR
    A["arch/01<br/>Monolithe modulaire<br/>+ assistant IA"] --> B["arch/02<br/>Microservices<br/>event-driven + vidéo"]
    B --> C["arch/03<br/>Serverless<br/>+ mobile"]
```

| Objectif | Comment |
|---|---|
| Architecture | Monolithe modulaire (Spring Modulith), puis extraction progressive en microservices |
| Rigueur bancaire | Ledger en double entrée, idempotence, authentification forte (SCA), audit |
| Ingénierie IA | RAG, agent avec tools, evals en CI, serveur MCP, sécurité IA |
| Méthode | Développement *spec-driven* avec Claude Code, relecture et synthèse de chaque PR |

---

## 2. Fonctionnalités

| Module | Fonctionnalités | Phase |
|---|---|---|
| **Clients** | Inscription (Keycloak), connexion / déconnexion, MFA, profil, KYC | 1 |
| **Comptes** | Comptes courant et épargne, IBAN / RIB, **pockets** (sous-comptes avec objectif) | 1 |
| **Virements** | Virement interne, vers une pocket, virement groupé, idempotence, plafonds, SCA au-delà de 500 € | 1 |
| **Transactions** | Historique filtrable (période, catégorie, montant), export CSV, catégorisation IA | 1 |
| **Cartes** | Cartes simulées : geler / dégeler, plafonds, paiement en ligne et à l'étranger | 1 |
| **Assistant IA** | Chat temps réel, réponses en streaming, RAG sur la doc bancaire, consultation des comptes, **virement préparé** (confirmé par le client) | 1 |
| **Conseiller** | Passage de l'IA à un humain avec résumé, back-office conseiller | 1 |
| **Appels** | Audio / vidéo avec le conseiller (WebRTC via LiveKit) | 2 |
| **Notifications** | In-app (WebSocket), web push, email, préférences par canal | 1 |
| **Documents** | Upload / téléchargement (S3, URLs pré-signées), pièces KYC | 1 |
| **Analytics** | Entrées / sorties par mois et par catégorie, insights IA | 1 → 2 |
| **Audit** | Journal immuable de toutes les actions, humaines et IA | 1 |
| **MCP** | Outils en lecture seule exposés aux clients IA (Claude Desktop…) | 1 |
| **Mobile** | React Native : connexion, soldes, chat, push | 3 |

---

## 3. Stack

| Couche | Technologies |
|---|---|
| Backend | Java 25 · Spring Boot 4.2 · Spring Modulith · **Spring AI 2.0** · Maven |
| Web | Angular 22 (standalone, signals, zoneless) · Vitest |
| Mobile *(phase 3)* | React Native |
| Données | PostgreSQL 17 + **pgvector** · Flyway · Redis 8 |
| Stockage objet | API S3 (SeaweedFS en local) |
| Messaging *(phase 2)* | Redpanda (compatible Kafka) · transactional outbox |
| Auth | Keycloak · OIDC Authorization Code + PKCE · BFF pour le web · JWT pour mobile / MCP |
| Temps réel | WebSocket (STOMP) · SSE · LiveKit (WebRTC) |
| IA | LLM via API · embeddings · pgvector · MCP |
| Tests | JUnit 5 · ArchUnit · Testcontainers · Vitest · Playwright · evals IA |
| Infra | Docker Compose · K3s · Helm · ArgoCD (GitOps) · Vault + External Secrets |
| Observabilité | OpenTelemetry → Grafana LGTM (Loki, Tempo, Prometheus/Mimir) |
| CI | GitHub Actions |
| Doc | springdoc-openapi · ADRs · Mermaid |

---

## 4. Architecture (phase 1)

```mermaid
flowchart TB
    subgraph Clients
        WEB["Angular SPA"]
        MOB["React Native<br/>(phase 3)"]
        MCPC["Client MCP<br/>(Claude Desktop)"]
    end

    KC["Keycloak<br/>OIDC + MFA"]

    subgraph Backend["Monolithe modulaire — Spring Boot"]
        BFF["Couche BFF<br/>session + CSRF"]
        RS["Resource server<br/>JWT"]
        MODS["Modules métier"]
        AI["Module IA<br/>RAG · agent · tools"]
        MCPS["Serveur MCP"]
    end

    PG[("PostgreSQL<br/>+ pgvector")]
    RD[("Redis<br/>sessions · idempotence")]
    S3[("Stockage S3")]
    LLM["API LLM"]
    OBS["Grafana LGTM"]

    WEB -- "cookie HttpOnly" --> BFF
    MOB -- "Bearer JWT" --> RS
    MCPC -- "OAuth" --> MCPS
    BFF -. "login OIDC" .-> KC
    RS -. "vérif. JWT" .-> KC
    BFF --> MODS
    RS --> MODS
    MCPS --> AI
    MODS <--> AI
    MODS --> PG
    MODS --> RD
    MODS --> S3
    AI --> PG
    AI --> LLM
    Backend -. "OTel" .-> OBS
```

### Modules

Chaque module ne communique avec les autres que par son **API publique** ou par des **événements**.
Les frontières sont vérifiées par ArchUnit et Spring Modulith : le build échoue si elles sont violées.

```mermaid
flowchart LR
    customers -- CustomerRegistered --> accounts
    payments -- "écritures" --> ledger
    accounts -- "ouverture, soldes" --> ledger
    payments -- TransferExecuted --> notifications
    payments -- TransferExecuted --> analytics
    payments -- TransferExecuted --> ai
    ai -- "tools lecture" --> accounts
    ai -- "prepareTransfer" --> payments
    conversations <--> ai
    conversations -- "handoff" --> notifications
    cards --> ledger
    documents --> customers
    customers & accounts & payments & cards & ai --> audit
```

### Structure d'un module

```
<module>/
├── api/             # controllers, DTOs, interfaces et événements publics
├── application/     # use cases
├── domain/          # entités et règles métier
└── infrastructure/  # JPA, clients externes, messaging
```

---

## 5. Flux clés

### Authentification web (BFF)

Aucun token n'arrive dans le navigateur : il ne reçoit qu'un cookie de session `HttpOnly`.

```mermaid
sequenceDiagram
    actor U as Client
    participant W as Angular
    participant B as Backend (BFF)
    participant K as Keycloak
    U->>W: Se connecter
    W->>B: /oauth2/authorization/keycloak
    B->>K: Authorization Code + PKCE
    K-->>U: Page de login (+ MFA)
    U->>K: Identifiants
    K-->>B: code → tokens (gardés côté serveur)
    B-->>W: Cookie de session HttpOnly
    W->>B: GET /api/v1/me (cookie + CSRF)
    B-->>W: Profil
```

### Virement via l'assistant IA

L'IA **prépare** le virement, le client le **confirme** avec MFA (voir ADR-0003).

```mermaid
sequenceDiagram
    actor U as Client
    participant A as Agent IA
    participant P as Payments
    participant L as Ledger
    U->>A: "Envoie 50 € à Sara"
    A->>P: tool prepareTransfer (client issu du SecurityContext)
    P-->>A: Virement PENDING_CONFIRMATION
    A-->>U: Récapitulatif + bouton Confirmer
    U->>P: Confirmer (step-up MFA si > 500 €)
    P->>L: Écriture double entrée (débit / crédit)
    L-->>P: OK
    P-->>U: EXECUTED + notification
```

### Cycle de vie d'un virement

```mermaid
stateDiagram-v2
    [*] --> CREATED
    CREATED --> PENDING_SCA: montant > 500 €
    CREATED --> EXECUTED: contrôles OK
    CREATED --> REJECTED: solde, plafond, compte inactif
    PENDING_SCA --> EXECUTED: MFA validée
    PENDING_SCA --> EXPIRED: 10 min
    EXECUTED --> [*]
    REJECTED --> [*]
    EXPIRED --> [*]
```

---

## 6. Choix d'architecture

| # | Décision | Pourquoi |
|---|---|---|
| [ADR-0001](docs/adr/0001-modular-monolith-first.md) | Monolithe modulaire d'abord, puis extraction | Un seul processus (12 Go de RAM), effort concentré sur le métier et l'IA, migration documentée |
| [ADR-0002](docs/adr/0002-double-entry-ledger.md) | Ledger en double entrée, écritures immuables | Solde exact, auditable, l'argent ne peut ni apparaître ni disparaître |
| [ADR-0003](docs/adr/0003-ai-never-moves-money.md) | L'IA ne déplace jamais d'argent | Protège contre les erreurs et les injections de prompt |
| [ADR-0004](docs/adr/0004-bff-authentication.md) | BFF pour le web, JWT pour mobile et MCP | Pas de token exposé au navigateur |
| [ADR-0012](docs/adr/0012-pessimistic-ledger-locking.md) | Verrou pessimiste ordonné sur les soldes | Jamais de solde négatif ni d'interblocage entre écritures, mesuré face au verrou optimiste |

**Règles bancaires appliquées partout :** montants en `BigDecimal` · idempotence sur chaque mouvement d'argent ·
rien n'est supprimé (statuts) · audit de toute action sensible · données personnelles masquées dans les logs ·
aucun vrai numéro de carte stocké.

**Choix volontairement écartés :** MongoDB (JSONB Postgres suffit) · ELK (trop gourmand, remplacé par Loki) ·
Jenkins (remplacé par GitHub Actions, 0 RAM locale) · LLM local (pas assez de RAM).

---

## 7. Environnements

```mermaid
flowchart LR
    DEV["dev<br/>Docker Compose<br/>+ IDE"] --> GH["GitHub Actions<br/>tests · ArchUnit · evals"]
    GH -- "image" --> REG[("Registre")]
    GIT["repo infra<br/>(Helm values)"] --> ARGO["ArgoCD"]
    ARGO --> STG["staging<br/>namespace K3s<br/>← develop"]
    ARGO --> PRD["prod<br/>namespace K3s<br/>← master"]
    REG --> ARGO
```

| Env | Où | Déployé depuis |
|---|---|---|
| dev | Docker Compose (profils `core`, `obs`, `storage`, `events`, `rtc`) | poste local |
| staging | K3s, namespace `staging` | `develop` via ArgoCD |
| prod | K3s, namespace `prod` | `master` via ArgoCD |

---

## 8. Plan

```mermaid
gantt
    title Phase 1 — monolithe modulaire (8 semaines)
    dateFormat YYYY-MM-DD
    axisFormat S%W
    section Socle
    Setup, auth BFF, profil, comptes   :s1, 2027-01-04, 7d
    Ledger et virements                :s2, after s1, 7d
    Transactions, virement groupé, cartes :s3, after s2, 7d
    section IA
    Chat temps réel et RAG             :s4, after s3, 7d
    Agent et handoff conseiller        :s5, after s4, 7d
    Evals, sécurité IA, MCP            :s6, after s5, 7d
    section Finitions
    Notifications, documents, analytics :s7, after s6, 7d
    K3s, ArgoCD, observabilité, démo   :s8, after s7, 7d
```

| Phase | Contenu | Branche |
|---|---|---|
| **1** | Monolithe modulaire, fonctionnalités bancaires, assistant IA complet | `arch/01-modular-monolith` |
| **2** | Appels audio/vidéo, Redpanda + outbox, extraction de `notifications`, `conversations` et `ai`, contract testing | `arch/02-microservices-events` |
| **3** | Fonctions serverless (relevés PDF, antivirus), application mobile, détection de fraude | `arch/03-serverless` |

Détail spec par spec : [`docs/roadmap.md`](docs/roadmap.md).

---

## 9. Méthode de travail

```mermaid
flowchart LR
    S["Spec<br/>(Ready)"] --> B["Claude :<br/>branche feature/*"]
    B --> T["Tests d'abord<br/>puis code"]
    T --> R["Relecture<br/>spec-reviewer"]
    R --> PR["PR → develop"]
    PR --> CI["CI verte"]
    CI --> H["Squash and merge<br/>dans develop"]
    H --> D["Synthèse<br/>docs/syntheses"]
```

- Une spec = une branche = une PR.
- L'agent IA et les evals sont **écrits à la main**.
- Commandes Claude Code : `/write-spec`, `/implement-spec`.

---

## 10. Démarrage rapide

```bash
cp .env.example .env
docker compose --profile core up -d     # Postgres, Redis, Keycloak, Mailpit
cd backend && ./mvnw spring-boot:run    # http://localhost:8080
cd web && npm install && npm start      # http://localhost:4200
```

Prérequis : Java 25, Node 24, Docker ([installation du poste](docs/setup-laptop.md)).
Au tout premier lancement, Keycloak met environ une minute à créer sa base.

**Avec des données de démonstration** — 12 mois d'historique pour `alice` et `bob`, créés si la base ne contient aucun client :

```bash
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Sur une base créée avant SPEC-005, il faut repartir de zéro : le realm Keycloak fixe désormais les identifiants d'`alice` et `bob`.
`docker compose --profile core down -v` **efface toutes les données locales** (PostgreSQL, Redis, Keycloak), puis `docker compose --profile core up -d` les recrée.

**Avec l'observabilité** (environ 1 Go de RAM en plus) :

```bash
docker compose --profile core --profile obs up -d
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=obs
```

Les traces sont dans Grafana : *Explore* → source *Tempo* → *Search*, service `ebank`.

| Service | URL | Identifiants (dev) |
|---|---|---|
| App web | http://localhost:4200 | clients : `alice` / `alice`, `bob` / `bob` · conseillère : `carla` / `carla` |
| API (Swagger) | http://localhost:8080/swagger-ui.html | — |
| Keycloak | http://localhost:8180 | `admin` / `admin` |
| Mailpit | http://localhost:8025 | — |
| Grafana (`--profile obs`) | http://localhost:3000 | `admin` / `admin` |

---

## 11. Structure du repo

```
ebank/
├── backend/          # Spring Boot (monolithe modulaire + BFF)
├── web/              # Angular
├── infra/            # Postgres init, realm Keycloak, Helm, ArgoCD
├── docs/
│   ├── specs/        # spécifications (source de vérité fonctionnelle)
│   ├── adr/          # décisions d'architecture
│   ├── syntheses/    # synthèse de chaque PR
│   ├── roadmap.md
│   ├── setup-laptop.md
│   └── git-workflow.md
├── .claude/          # commandes et agents Claude Code
├── CLAUDE.md         # règles du projet
└── compose.yaml
```