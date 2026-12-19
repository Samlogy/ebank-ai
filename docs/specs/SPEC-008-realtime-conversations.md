# SPEC-008 — Conversations temps réel

| Champ | Valeur |
|---|---|
| Statut | Ready |
| Module(s) | `conversations` (+ port `ai.api.Assistant`) |
| Phase / semaine | Phase 1 / S4 |
| Implémenté par | Claude |
| Dépend de | SPEC-001, SPEC-002 |
| ADR liés | 0006 (à écrire : WebSocket/STOMP vs SSE) |

## 1. Contexte et objectif
Le socle de messagerie temps réel entre le client, l'**assistant IA** et, plus tard, un **conseiller**.
Cette spec livre le canal (WebSocket STOMP), la persistance et le streaming des réponses.
L'assistant est un **bouchon** (écho en streaming) remplacé par le RAG (SPEC-009) puis l'agent (SPEC-010).

## 2. User stories
- En tant que **client**, je veux ouvrir une conversation, envoyer des messages et voir les réponses s'afficher au fil de l'eau.
- En tant que **client**, je veux retrouver mes conversations passées.

## 3. Critères d'acceptation
- [ ] **AC-1** — Given un client connecté (cookie de session BFF), When il ouvre une connexion WebSocket sur `/ws`, Then elle est authentifiée par la session ; sans session → refus. Le jeton CSRF est exigé à la connexion STOMP.
- [ ] **AC-2** — Given `POST /api/v1/conversations`, Then une conversation `OPEN` avec `handledBy = AI` est créée.
- [ ] **AC-3** — Given une conversation, When le client envoie `SEND /app/conversations/{id}/messages { clientMessageId, text }`, Then le message est persisté, renvoyé avec son `id` serveur sur `/user/queue/conversations/{id}`, et un `clientMessageId` déjà vu n'est pas dupliqué.
- [ ] **AC-4** — Given un message client, When l'assistant répond, Then le client reçoit des événements `ASSISTANT_DELTA { messageId, delta }` puis `ASSISTANT_COMPLETED { messageId, fullText }` ; le message complet est persisté une seule fois.
- [ ] **AC-5** — Given une conversation d'un autre client, When on tente de s'y abonner ou d'y envoyer, Then refus (intercepteur de canal STOMP vérifiant la propriété).
- [ ] **AC-6** — Given plus de 20 messages/minute d'un client, Then `RATE_LIMITED` (compteur Redis) et le message n'est pas transmis à l'assistant.
- [ ] **AC-7** — Given un texte > 2 000 caractères ou vide, Then rejet avec erreur sur `/user/queue/errors`.
- [ ] **AC-8** — Given `GET /api/v1/conversations` et `GET /api/v1/conversations/{id}/messages?before=&limit=`, Then liste et historique paginé du client.
- [ ] **AC-9** — Given une coupure réseau, When le client se reconnecte, Then le front recharge les messages manquants via REST (`after=<dernier id>`).
- [ ] **AC-10** — Web : widget de chat (panneau latéral sur toutes les pages + page `/assistant`), affichage progressif, indicateur « l'assistant écrit… », reconnexion automatique avec backoff.

## 4. Contrat
```yaml
# REST
paths:
  /api/v1/conversations:                    { get: {}, post: {} }
  /api/v1/conversations/{id}:               { get: {} }
  /api/v1/conversations/{id}/messages:      { get: { parameters: [before, after, limit] } }
  /api/v1/conversations/{id}/close:         { post: {} }
# STOMP
# SEND      /app/conversations/{id}/messages     { clientMessageId: uuid, text: string }
# SUBSCRIBE /user/queue/conversations/{id}       événements ci-dessous
# SUBSCRIBE /user/queue/errors
# Événements : MESSAGE_CREATED, ASSISTANT_DELTA, ASSISTANT_COMPLETED, ASSISTANT_FAILED,
#              STATUS_CHANGED, ACTION_PROPOSED (SPEC-010), ADVISOR_JOINED (SPEC-011)
```

## 5. Modèle de données
Schéma `conversations` :
- `conversation(id, customer_id, status [OPEN, WAITING_ADVISOR, WITH_ADVISOR, CLOSED], handled_by [AI, ADVISOR], advisor_id, subject, created_at, closed_at, version)`
- `message(id, conversation_id, author_type [CUSTOMER, AI, ADVISOR, SYSTEM], author_id, client_message_id, content TEXT, metadata JSONB, created_at)` + `UNIQUE(conversation_id, client_message_id)`

## 6. Événements
`ConversationStarted`, `CustomerMessageReceived`, `AssistantMessageCompleted`, `ConversationClosed` → `audit` (sans contenu), `ai` (SPEC-010).

## 7. Règles métier et cas limites
- Port `ai.api.Assistant` : `Flux<String> reply(ConversationContext ctx)` ; implémentation bouchon `EchoAssistant` (profil par défaut tant que SPEC-009 n'est pas livrée).
- Erreur ou timeout de l'assistant (30 s) → `ASSISTANT_FAILED` + message système « Je rencontre un problème, voulez-vous parler à un conseiller ? ».
- Broker STOMP **simple en mémoire** en phase 1 (une instance) ; relais externe en phase 2.

## 8. Exigences non fonctionnelles
- Le contenu des messages n'est jamais loggé.
- Test d'intégration WebSocket avec `WebSocketStompClient` sur le port aléatoire.

## 9. UI
Bulles par auteur, markdown simple dans les réponses de l'assistant, horodatage, bouton « Parler à un conseiller » (actif en SPEC-011).

## 10. Hors périmètre
Pièces jointes (SPEC-017), handoff (SPEC-011), audio/vidéo (phase 2).

## 11. Notes pour l'implémentation
ADR-0006 : expliquer pourquoi WebSocket (bidirectionnel, conseiller humain) plutôt que SSE seul.
