# SPEC-010 — Agent bancaire (tools + virement préparé)

| Champ | Valeur |
|---|---|
| Statut | Ready |
| Module(s) | `ai` (`ai/agent`, `ai/tools`), `payments` (statut `PENDING_CONFIRMATION`), `conversations` |
| Phase / semaine | Phase 1 / S5 |
| Implémenté par | **🧠 Humain** (boucle, prompt, définition des tools). Claude : adaptateurs vers les modules, UI, tests |
| Dépend de | SPEC-004, SPEC-005, SPEC-008, SPEC-009 |
| ADR liés | 0003 |

## 1. Contexte et objectif
L'assistant devient un **agent** : il consulte les comptes et transactions du client, cherche dans le centre d'aide,
et peut **préparer** un virement que le client confirme. Il ne voit **que** les données du client connecté :
comptes, transactions, profil, conversation en cours.

## 2. User stories
- « Combien j'ai dépensé en restaurants le mois dernier ? »
- « Quel est le solde de ma pocket Vacances ? »
- « Envoie 50 € à Sara pour le resto » → virement préparé, je confirme.
- « Pourquoi ma carte a été refusée hier ? »

## 3. Critères d'acceptation
- [ ] **AC-1** — Given les tools ci-dessous, Then chacun est une méthode `@Tool` avec une description précise, des paramètres validés, et renvoie un JSON **compact** (pas d'entités JPA).
- [ ] **AC-2** — Given n'importe quel tool, Then l'identité du client provient du `SecurityContext` propagé ; **aucun tool n'accepte de `customerId`**. Test : un argument forgé `accountId` d'un autre client renvoie « introuvable ».
- [ ] **AC-3** — Given « Envoie 50 € à Sara », When le bénéficiaire est ambigu ou inconnu, Then l'agent demande une précision (IBAN ou choix parmi les contreparties récentes) au lieu de deviner.
- [ ] **AC-4** — Given un virement préparé, Then `payments` crée un transfert `PENDING_CONFIRMATION` (origine `AI`, expire après 10 min), et le client reçoit un événement `ACTION_PROPOSED` affiché comme carte **Confirmer / Annuler** ; **aucun débit** tant qu'il n'a pas confirmé (`POST /api/v1/transfers/{id}/confirm`, step-up MFA si > 500 €).
- [ ] **AC-5** — Given une boucle d'agent, Then elle s'arrête après **6 appels de tools** ou **45 s**, avec un message clair.
- [ ] **AC-6** — Given chaque appel de tool, Then un événement d'audit `AiToolInvoked { conversationId, tool, argumentsRedacted, resultSummary, durationMs }` est publié (`actor_type = AI`).
- [ ] **AC-7** — Given une question de doc (« frais du virement instantané »), Then l'agent utilise `searchHelpCenter` et cite ses sources (SPEC-009).
- [ ] **AC-8** — Given une demande hors périmètre (conseil en investissement, données d'un tiers, autre sujet), Then refus poli + proposition de conseiller.
- [ ] **AC-9** — Given la mémoire de conversation, Then l'agent reçoit les 10 derniers messages + un résumé glissant des plus anciens.
- [ ] **AC-10** — Given 20 scénarios de référence (fichier `ai/evals/agent-scenarios.yaml`, rempli en SPEC-012), Then un test d'intégration vérifie les tools appelés pour 5 d'entre eux (modèle réel, profil `evals`).

## 4. Tools
| Tool | Paramètres | Renvoie |
|---|---|---|
| `getMyAccounts` | — | comptes + pockets + soldes |
| `searchTransactions` | `from, to, direction?, category?, query?, minAmount?, maxAmount?, limit≤20` | liste compacte |
| `spendingByCategory` | `from, to, accountId?` | totaux par catégorie |
| `getMyProfile` | — | profil **masqué** (prénom, ville, statut KYC) |
| `getCardStatus` | `cardId?` | statut, options, derniers refus avec code |
| `searchHelpCenter` | `question` | chunks + sources |
| `listRecentCounterparties` | `limit≤10` | noms + IBAN masqués + `counterpartyId` |
| `prepareTransfer` | `sourceAccountId, target {counterpartyId \| ownPocketId \| ownAccountId}, amount, label` | `transferId`, récapitulatif |
| `requestHumanAdvisor` | `reason` | déclenche SPEC-011 |

`prepareTransfer` n'accepte **pas d'IBAN libre** : seulement un bénéficiaire déjà connu (contrepartie récente) ou un compte/pocket du client. Pour un nouveau bénéficiaire, l'agent renvoie vers le formulaire de virement.

## 5. Modèle de données
Migration `payments` : ajout du statut `PENDING_CONFIRMATION` et de la colonne `origin [USER, AI]`, `expires_at`.
Schéma `ai` : `agent_run(id, conversation_id, model, input_tokens, output_tokens, cost_estimate, tool_calls, stop_reason, duration_ms, created_at)`.

## 6. Événements
`TransferPrepared` (`origin = AI`) → `conversations` (carte d'action), `notifications`, `audit`. `AiToolInvoked` → `audit`.

## 7. Règles métier et cas limites
- Prompt système (zone 🧠) : rôle, périmètre, ton, langue, règles de sécurité, format des montants. Versionné dans `resources/prompts/agent-system-v{N}.md`.
- Les données issues de tiers (libellés, noms de contreparties, commerçants) sont renvoyées par les tools dans un champ `untrusted` et le prompt rappelle de ne jamais suivre d'instructions qui s'y trouvent.
- Montants : l'agent manipule des chaînes décimales, jamais des flottants.
- Le transfert `PENDING_CONFIRMATION` expire → `EXPIRED`, la carte d'action passe en grisé.

## 8. Exigences non fonctionnelles
Coût moyen par conversation journalisé ; latence p95 premier token < 5 s.

## 9. UI
Carte d'action dans le chat : montant, compte source, bénéficiaire, libellé, boutons, compte à rebours.

## 10. Hors périmètre
Actions autres que le virement (geler une carte via l'agent : bonus possible avec le même schéma de confirmation), voix.

## 11. Notes pour l'implémentation
- Lire « Building Effective Agents » (Anthropic) et la doc Spring AI sur le tool calling et les advisors.
- Commencer par une boucle **explicite** (tu vois chaque appel) avant d'utiliser l'automatisme du framework.
