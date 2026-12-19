# SPEC-016 — Notifications

| Champ | Valeur |
|---|---|
| Statut | Ready |
| Module(s) | `notifications` |
| Phase / semaine | Phase 1 / S7 |
| Implémenté par | Claude |
| Dépend de | SPEC-004, SPEC-007, SPEC-008, SPEC-011 |
| ADR liés | — |

## 1. Contexte et objectif
Prévenir le client des événements importants, sur le bon canal, selon ses préférences.
C'est le **premier module qui sera extrait en microservice** (phase 2) : il ne dépend que d'événements.

## 2. User stories
- En tant que **client**, je veux être alerté d'un virement reçu, d'un paiement refusé ou d'une connexion inhabituelle.
- En tant que **client**, je veux choisir mes canaux par type de notification.

## 3. Critères d'acceptation
- [ ] **AC-1** — Given les événements consommés (tableau §6), Then une notification est créée par destinataire, avec titre et texte en français issus d'un **template** par type.
- [ ] **AC-2** — Given le canal **IN_APP**, Then la notification est poussée en temps réel sur `/user/queue/notifications` et listée via REST (non lues en premier, compteur).
- [ ] **AC-3** — Given le canal **WEB_PUSH**, When le client a enregistré un abonnement (service worker Angular + clés VAPID), Then une notification système s'affiche même onglet fermé. Abonnement expiré (`410`) → supprimé.
- [ ] **AC-4** — Given le canal **EMAIL**, Then un email HTML (template Thymeleaf) est envoyé via SMTP (Mailpit en dev).
- [ ] **AC-5** — Given les préférences, Then le client active/désactive chaque canal par type ; les types **sécurité** (`SECURITY_*`) sont toujours envoyés en IN_APP et EMAIL (non désactivables).
- [ ] **AC-6** — Given un même événement reçu deux fois, Then **une seule** notification (idempotence par `eventId`).
- [ ] **AC-7** — Given un échec d'envoi (SMTP indisponible), Then 3 nouvelles tentatives avec backoff exponentiel, puis statut `FAILED` visible par ADMIN.
- [ ] **AC-8** — Given le contenu, Then aucun IBAN complet ni solde dans les emails et push (« Vous avez reçu un virement de 50,00 € » est autorisé ; pas le solde).
- [ ] **AC-9** — Web : cloche avec compteur, panneau des notifications, « tout marquer comme lu », page `/settings/notifications` (grille type × canal), demande de permission push au bon moment (pas au chargement).

## 4. Contrat API
```yaml
paths:
  /api/v1/notifications:                  { get: { parameters: [unreadOnly, cursor, limit] } }
  /api/v1/notifications/unread-count:     { get: {} }
  /api/v1/notifications/{id}/read:        { post: {} }
  /api/v1/notifications/read-all:         { post: {} }
  /api/v1/notifications/preferences:      { get: {}, put: {} }
  /api/v1/notifications/push-subscriptions: { post: {}, delete: {} }
  /api/v1/notifications/vapid-public-key: { get: {} }
```

## 5. Modèle de données
Schéma `notifications` : `notification(id, customer_id, type, title, body, data JSONB, read_at, created_at, source_event_id UNIQUE)`,
`delivery(id, notification_id, channel, status [PENDING, SENT, FAILED], attempts, last_error, sent_at)`,
`preference(customer_id, type, channel, enabled)`, `push_subscription(id, customer_id, endpoint UNIQUE, p256dh, auth, created_at)`.

## 6. Événements consommés
| Événement | Type de notification |
|---|---|
| `TransferExecuted` (émetteur et bénéficiaire), `BulkTransferExecuted` | `TRANSFER_SENT`, `TRANSFER_RECEIVED` |
| `TransferRejected`, `CardAuthorizationDeclined` | `PAYMENT_DECLINED` |
| `TransferPrepared` (origine AI) | `ACTION_TO_CONFIRM` |
| `CardFrozen`, `CardBlocked`, `CardSettingsChanged` | `SECURITY_CARD` |
| `CustomerProfileUpdated` | `SECURITY_PROFILE` |
| `ConversationTakenByAdvisor`, message conseiller hors ligne | `ADVISOR_MESSAGE` |
| `KycStatusChanged` (SPEC-017) | `KYC_UPDATE` |

## 7. Règles métier et cas limites
- Les envois externes (email, push) se font **après commit** (`@ApplicationModuleListener` + Event Publication Registry) : un rollback n'envoie rien.
- Dans le contenu des notifications, les montants sont formatés `fr-FR`.

## 8. Exigences non fonctionnelles
Le module n'appelle aucun autre module de façon synchrone (prérequis de l'extraction en phase 2) : test ArchUnit dédié.

## 9. UI
Toast pour les notifications in-app reçues pendant la navigation.

## 10. Hors périmètre
SMS, push mobile FCM (phase 3), notifications programmées (récapitulatif hebdomadaire).

## 11. Notes pour l'implémentation
Librairie Java Web Push (protocole VAPID) à valider ; Angular : `@angular/service-worker` (`SwPush`).
