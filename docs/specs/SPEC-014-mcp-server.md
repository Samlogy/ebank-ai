# SPEC-014 — Serveur MCP

| Champ | Valeur |
|---|---|
| Statut | Ready |
| Module(s) | `ai` (`ai/mcp`) |
| Phase / semaine | Phase 1 / S6 |
| Implémenté par | Claude |
| Dépend de | SPEC-010, SPEC-013 |
| ADR liés | 0004 |

## 1. Contexte et objectif
Exposer les capacités **en lecture seule** de NovaBank à n'importe quel client IA compatible MCP (Claude Code, Claude Desktop, MCP Inspector),
de façon sécurisée (OAuth Keycloak), en **réutilisant les mêmes tools** que l'agent.

## 2. User stories
- En tant que **client**, je veux demander à mon assistant IA personnel « fais le point sur mes dépenses du mois » en connectant ma banque.

## 3. Critères d'acceptation
- [ ] **AC-1** — Given le starter serveur MCP de Spring AI 2.0, Then un endpoint MCP en transport **Streamable HTTP** est exposé sur `/mcp`.
- [ ] **AC-2** — Given une requête sans token ou avec un token sans scope `mcp:read`, Then `401`/`403` avec l'en-tête `WWW-Authenticate` attendu par la spec MCP (métadonnées de ressource protégée pointant vers Keycloak).
- [ ] **AC-3** — Given Keycloak, Then un client `ebank-mcp` (public, PKCE) et un client scope `mcp:read` (audience `ebank-mcp`) sont ajoutés au realm exporté.
- [ ] **AC-4** — Given un token valide, Then les tools suivants sont listés et fonctionnent : `list_accounts`, `search_transactions`, `spending_by_category`, `get_card_status`, `search_help_center`. **Aucun** tool `prepare_transfer` ni `request_advisor`.
- [ ] **AC-5** — Given les tools MCP, Then ils délèguent aux **mêmes beans** que l'agent (pas de duplication) et appliquent le masquage de SPEC-013.
- [ ] **AC-6** — Given une **resource** `novabank://help/{docId}`, Then les articles du centre d'aide sont lisibles ; un **prompt** `monthly_review` est proposé.
- [ ] **AC-7** — Given chaque appel, Then audit `AiToolInvoked` avec `channel = MCP` et `clientId`.
- [ ] **AC-8** — Given le rate limiting, Then 60 appels/min par utilisateur.
- [ ] **AC-9** — Given `docs/mcp.md`, Then la connexion est documentée pas à pas avec MCP Inspector et Claude Code (`claude mcp add --transport http novabank http://localhost:8080/mcp`), captures d'écran incluses.

## 4. Contrat
Tools MCP (noms en snake_case, descriptions en anglais pour l'interopérabilité) :
| Tool | Entrée | Sortie |
|---|---|---|
| `list_accounts` | — | comptes, pockets, soldes |
| `search_transactions` | `from, to, category?, query?, limit≤50` | transactions compactes |
| `spending_by_category` | `from, to` | totaux |
| `get_card_status` | — | cartes, options, derniers refus |
| `search_help_center` | `question` | extraits + sources |

## 5. Modèle de données
Aucun.

## 6. Événements
`AiToolInvoked` (channel `MCP`).

## 7. Règles métier et cas limites
- Le serveur MCP vit dans le monolithe en phase 1 (même processus) ; extractible en phase 2.
- Les annotations MCP de tool indiquent `readOnlyHint: true`.

## 8. Exigences non fonctionnelles
Test d'intégration avec le client MCP Java (Spring AI) : liste des tools + appel avec un JWT de test.

## 9. UI
Page « Applications connectées » (bonus) : liste des clients MCP autorisés via la console de compte Keycloak.

## 10. Hors périmètre
Tools d'écriture, enregistrement dynamique de clients.

## 11. Notes pour l'implémentation
Vérifier dans la doc Spring AI 2.0 la configuration exacte du serveur MCP sécurisé OAuth (la spec MCP a évolué : version 2025-11-25).
