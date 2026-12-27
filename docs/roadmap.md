# Roadmap — NovaBank

Budget : ~2 h/jour, ~110 h pour la phase 1. Une spec = une PR. 🧠 = écrit par moi, 🤖 = Claude, 🧠/🤖 = mixte.
Respecter l'ordre : chaque spec dépend des précédentes (voir le champ « Dépend de »).

## Phase 1 — Monolithe modulaire + IA (8 semaines) → branche figée `arch/01-modular-monolith`

| Sem. | Spec | Sujet | Qui | Statut |
|---|---|---|---|---|
| S1 | [SPEC-001](specs/SPEC-001-project-setup.md) | Setup : backend, web, BFF Keycloak, ArchUnit, CI | 🤖 | Done |
| S1 | [SPEC-002](specs/SPEC-002-customer-profile.md) | Profil client, provisioning, audit minimal | 🤖 | Done |
| S1–2 | [SPEC-003](specs/SPEC-003-accounts-pockets.md) | Comptes, IBAN, pockets | 🤖 | Done |
| S2 | [SPEC-004](specs/SPEC-004-ledger-transfers.md) | **Ledger double entrée + virements internes + SCA** | 🤖 | Done |
| S3 | [SPEC-005](specs/SPEC-005-transaction-history.md) | Historique (projection CQRS, filtres, curseur, CSV) + données de démo | 🤖 | Done |
| S3 | [SPEC-006](specs/SPEC-006-bulk-transfer.md) | Virement groupé | 🧠/🤖 | In Progress |
| S3 | [SPEC-007](specs/SPEC-007-cards.md) | Cartes simulées + simulateur d'autorisation | 🤖 | Ready |
| S4 | [SPEC-008](specs/SPEC-008-realtime-conversations.md) | Conversations temps réel (WebSocket/STOMP, streaming) | 🤖 | Ready |
| S4 | [SPEC-009](specs/SPEC-009-rag-help-center.md) | **RAG** centre d'aide (pgvector, hybride, citations) | 🧠/🤖 | Ready |
| S5 | [SPEC-010](specs/SPEC-010-banking-agent.md) | **Agent** : tools + virement préparé | 🧠 | Ready |
| S5 | [SPEC-011](specs/SPEC-011-advisor-handoff-backoffice.md) | Passage au conseiller + back-office | 🤖 | Ready |
| S6 | [SPEC-012](specs/SPEC-012-ai-evals.md) | **Evals** + gate CI | 🧠 | Ready |
| S6 | [SPEC-013](specs/SPEC-013-ai-security.md) | **Sécurité IA** + red team | 🧠/🤖 | Ready |
| S6 | [SPEC-014](specs/SPEC-014-mcp-server.md) | Serveur **MCP** | 🤖 | Ready |
| S7 | [SPEC-015](specs/SPEC-015-ai-categorization.md) | Catégorisation IA (règles → cache → LLM) | 🤖 | Ready |
| S7 | [SPEC-016](specs/SPEC-016-notifications.md) | Notifications (in-app, web push, email) | 🤖 | Ready |
| S7 | [SPEC-017](specs/SPEC-017-documents-storage.md) | Documents S3 + KYC | 🤖 | Ready |
| S7 | [SPEC-018](specs/SPEC-018-analytics.md) | Analytics + insights IA | 🤖 | Ready |
| S8 | [SPEC-019](specs/SPEC-019-k3s-gitops-deployment.md) | K3s, Helm, ArgoCD, Vault, LGTM | 🧠/🤖 | Ready |
| S8 | — | README portfolio, captures, vidéo démo 3 min, tag `v1.0` | 🧠 | — |

### ADRs à écrire pendant la phase 1
| ADR | Sujet | Spec |
|---|---|---|
| [0005](adr/0005-bulk-transfer-all-or-nothing.md) | Virement groupé : tout ou rien vs partiel, 1 écriture vs N (écrit) | SPEC-006 |
| 0006 | WebSocket/STOMP vs SSE | SPEC-008 |
| 0007 | Chunking et recherche hybride (avec chiffres des evals) | SPEC-009 |
| 0008 | Stratégie d'évaluation | SPEC-012 |
| 0009 | Modèle de menace IA | SPEC-013 |
| 0010 | URLs pré-signées | SPEC-017 |
| 0011 | GitOps et gestion des secrets | SPEC-019 |
| [0012](adr/0012-pessimistic-ledger-locking.md) | Verrouillage des soldes du ledger (écrit) | SPEC-004 |

### Conseils de rythme
- Si une semaine déborde, **décaler** plutôt que bâcler les specs clés (004, 010, 012) : ce sont elles qui comptent en entretien.
- Specs reportables sans casser la suite : 006, 007 (sauf le simulateur, utile au seed), 014, 018 (insights).

## Phase 2 — Microservices event-driven → `arch/02-microservices-events`
- Appel audio/vidéo conseiller (LiveKit) lié à la conversation
- Redpanda + transactional outbox (externalisation des événements Spring Modulith)
- Extraction de `notifications`, puis `conversations` + `ai`
- Contract testing (Pact), AsyncAPI, CQRS par événements pour `analytics`

## Phase 3 — Serverless + mobile → `arch/03-serverless`
- 1–2 fonctions (Knative) : relevé PDF, antivirus des uploads
- React Native minimal : login PKCE, soldes, chat, push FCM
- Détection de fraude (règles + explication IA)
