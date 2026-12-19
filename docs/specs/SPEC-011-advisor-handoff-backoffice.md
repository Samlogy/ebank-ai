# SPEC-011 — Passage au conseiller et back-office

| Champ | Valeur |
|---|---|
| Statut | Ready |
| Module(s) | `conversations`, `ai` (résumé), `customers`/`accounts`/`transactions` (vue client en lecture) |
| Phase / semaine | Phase 1 / S5 |
| Implémenté par | Claude |
| Dépend de | SPEC-008, SPEC-010 |
| ADR liés | — |

## 1. Contexte et objectif
Le client peut demander un humain à tout moment. Le conseiller reçoit la conversation **avec un résumé généré par l'IA**,
répond en temps réel et dispose d'une vue client en lecture seule. C'est aussi la base des appels audio/vidéo de la phase 2.

## 2. User stories
- En tant que **client**, je veux parler à un conseiller sans tout réexpliquer.
- En tant que **conseiller**, je veux une file d'attente, prendre une conversation, voir le contexte client, répondre et clôturer.

## 3. Critères d'acceptation
- [ ] **AC-1** — Given une conversation `OPEN`, When le client clique « Parler à un conseiller » ou l'agent appelle `requestHumanAdvisor`, Then statut `WAITING_ADVISOR`, l'IA arrête de répondre, le client voit sa position dans la file.
- [ ] **AC-2** — Given le passage en attente, Then un **résumé structuré** est généré (structured output) : `{ motif, contexteClient, actionsDejaTentees[], informationsManquantes[], urgence [LOW|MEDIUM|HIGH], sentiment }`, stocké sur la conversation.
- [ ] **AC-3** — Given un utilisateur `ADVISOR`, When il ouvre `/advisor`, Then il voit la file (triée par urgence puis ancienneté), mise à jour en temps réel (`/topic/advisor/queue`).
- [ ] **AC-4** — Given deux conseillers qui prennent la même conversation simultanément, Then un seul réussit (verrou optimiste), l'autre reçoit `409 ALREADY_TAKEN`.
- [ ] **AC-5** — Given une conversation prise, Then statut `WITH_ADVISOR`, le client reçoit `ADVISOR_JOINED { advisorFirstName }`, les messages circulent dans les deux sens en temps réel.
- [ ] **AC-6** — Given une conversation prise, When le conseiller ouvre la **vue client**, Then il voit : profil (téléphone et adresse masqués, bouton « afficher » audité), comptes et soldes, 30 dernières transactions, cartes et derniers refus. **Lecture seule**, accès limité aux clients dont il a une conversation `WITH_ADVISOR` ; chaque consultation publie `CustomerDataAccessedByAdvisor`.
- [ ] **AC-7** — Given un conseiller, When il demande une suggestion, Then l'IA propose un **brouillon** de réponse qu'il modifie avant envoi (jamais envoyé automatiquement).
- [ ] **AC-8** — Given `POST …/close { resolution, note }`, Then statut `CLOSED`, le client peut noter l'échange (1–5).
- [ ] **AC-9** — Given un client `CUSTOMER`, When il appelle une route `/api/v1/advisor/**`, Then `403`.
- [ ] **AC-10** — Given une attente > 15 min, Then le client reçoit un message système proposant d'être rappelé (enregistre la demande).
- [ ] **AC-11** — Web : application conseiller (routes `/advisor/**` protégées par rôle) : file, conversation, vue client 360°, bouton suggestion, clôture.

## 4. Contrat API
```yaml
paths:
  /api/v1/conversations/{id}/handoff:                  { post: { summary: "Client : demander un conseiller" } }
  /api/v1/conversations/{id}/rating:                   { post: {} }
  /api/v1/advisor/queue:                               { get: {} }
  /api/v1/advisor/conversations/{id}/take:             { post: {} }
  /api/v1/advisor/conversations/{id}:                  { get: { summary: "Conversation + résumé IA" } }
  /api/v1/advisor/conversations/{id}/customer-view:    { get: {} }
  /api/v1/advisor/conversations/{id}/suggest-reply:    { post: {} }
  /api/v1/advisor/conversations/{id}/close:            { post: {} }
# STOMP conseiller : SEND /app/advisor/conversations/{id}/messages ; SUBSCRIBE /topic/advisor/queue, /user/queue/advisor/conversations/{id}
```

## 5. Modèle de données
`conversations.conversation` : ajout `handoff_requested_at`, `taken_at`, `summary JSONB`, `urgency`, `resolution`, `rating`, `callback_requested`.

## 6. Événements
`HandoffRequested`, `ConversationTakenByAdvisor`, `ConversationClosed`, `CustomerDataAccessedByAdvisor` → `audit`, `notifications`.

## 7. Règles métier et cas limites
- Un conseiller : max 3 conversations `WITH_ADVISOR` simultanées.
- Si le conseiller se déconnecte > 5 min, la conversation retourne en file.
- Le résumé ne contient ni IBAN complet ni coordonnées.

## 8. Exigences non fonctionnelles
Toute lecture de données client par un conseiller est auditée (exigence bancaire réelle).

## 9. UI
Back-office sobre et dense : file à gauche, conversation au centre, vue client à droite.

## 10. Hors périmètre
Appel audio/vidéo (phase 2), transfert entre conseillers, statistiques de support.

## 11. Notes pour l'implémentation
Le résumé et la suggestion réutilisent le même `ChatClient` avec des prompts dédiés versionnés dans `resources/prompts/`.
