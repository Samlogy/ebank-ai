# SPEC-002 — Profil client (inscription, provisioning, profil)

| Champ | Valeur |
|---|---|
| Statut | In Progress |
| Module(s) | `customers`, `audit` (événement seulement) |
| Phase / semaine | Phase 1 / S1 |
| Implémenté par | Claude |
| Dépend de | SPEC-001 |
| ADR liés | 0004 |

## 1. Contexte et objectif
Keycloak gère les identifiants (inscription, mot de passe, MFA). L'application gère le **profil métier** du client.
Le profil est créé automatiquement à la première connexion (*just-in-time provisioning*).

## 2. User stories
- En tant que **visiteur**, je veux créer un compte afin d'accéder à la banque.
- En tant que **client**, je veux consulter et modifier mon profil (téléphone, adresse).
- En tant que **client**, je ne dois jamais pouvoir lire ou modifier le profil d'un autre client.

## 3. Critères d'acceptation
- [x] **AC-1** — Given un utilisateur Keycloak **ayant le rôle `CUSTOMER`** et sans profil, When il appelle pour la première fois une route `/api/**`, Then un `Customer` est créé avec `keycloakId = sub`, `email`, `firstName`, `lastName` issus du token, statut `ACTIVE`, et l'événement `CustomerRegistered` est publié **une seule fois** (même avec 10 requêtes concurrentes).
- [x] **AC-2** — Given un client connecté, When `GET /api/v1/customers/me`, Then il reçoit son profil complet.
- [x] **AC-3** — Given un client connecté, When `PATCH /api/v1/customers/me` avec `phone` au format E.164 et `address`, Then le profil est mis à jour et `CustomerProfileUpdated` est publié avec la **liste des champs modifiés** (pas leurs valeurs).
- [x] **AC-4** — Given un `phone` invalide (`"06abc"`), When `PATCH`, Then `400` avec `ProblemDetail` et le détail par champ.
- [x] **AC-5** — Given une tentative de modifier `email`, `keycloakId` ou `status` via `PATCH`, Then ces champs sont ignorés ou refusés (`400`) — l'email se change dans Keycloak.
- [x] **AC-6** — Given n'importe quel endpoint `customers`, Then aucune route n'accepte un ID client en paramètre : le client est toujours résolu depuis le `SecurityContext`.
- [x] **AC-7** — Given les logs applicatifs, When un profil est créé ou modifié, Then email, téléphone et adresse n'apparaissent **jamais** en clair.
- [ ] **AC-8** — Web : page `/profile` affichant le profil, formulaire d'édition (Signal Forms ou Reactive Forms) avec validation côté client, message de succès / erreur.

## 4. Contrat API
```yaml
paths:
  /api/v1/customers/me:
    get:
      responses:
        "200": { content: { application/json: { schema: { $ref: "#/components/schemas/CustomerProfile" } } } }
        "403": { description: Utilisateur sans profil client (ACCESS_DENIED) }
    patch:
      requestBody:
        content:
          application/json:
            schema: { $ref: "#/components/schemas/UpdateProfileRequest" }
      responses:
        "200": { content: { application/json: { schema: { $ref: "#/components/schemas/CustomerProfile" } } } }
        "400": { description: "Validation (ProblemDetail, VALIDATION_ERROR avec le détail par champ dans errors[], ou FIELD_NOT_EDITABLE sans errors[])" }
        "403": { description: Client suspendu ou clôturé (CUSTOMER_NOT_ACTIVE) }
        "409": { description: Profil modifié au même moment (CONCURRENT_UPDATE) }
components:
  schemas:
    CustomerProfile:
      type: object
      properties:
        id:          { type: string, format: uuid }
        username:    { type: string }
        email:       { type: string }
        firstName:   { type: string }
        lastName:    { type: string }
        phone:       { type: string, example: "+33612345678" }
        address:     { $ref: "#/components/schemas/Address" }
        status:      { type: string, enum: [ACTIVE, SUSPENDED, CLOSED] }
        kycStatus:   { type: string, enum: [NOT_STARTED, PENDING, VERIFIED, REJECTED] }
        createdAt:   { type: string, format: date-time }
    UpdateProfileRequest:
      type: object
      properties:
        phone:   { type: string, pattern: "^\\+[1-9]\\d{7,14}$" }
        address: { $ref: "#/components/schemas/Address" }
    Address:
      type: object
      required: [line1, postalCode, city, country]
      properties:
        line1:      { type: string, maxLength: 120 }
        line2:      { type: string, maxLength: 120 }
        postalCode: { type: string, maxLength: 12 }
        city:       { type: string, maxLength: 80 }
        country:    { type: string, pattern: "^[A-Z]{2}$", description: ISO 3166-1 alpha-2 }
```

## 5. Modèle de données
Schéma `customers`, table `customer` :
`id UUID PK`, `keycloak_id VARCHAR UNIQUE NOT NULL`, `username`, `email`, `first_name`, `last_name`, `phone`,
`address_line1`, `address_line2`, `postal_code`, `city`, `country CHAR(2)`, `status`, `kyc_status`,
`created_at TIMESTAMPTZ`, `updated_at TIMESTAMPTZ`, `version BIGINT` (verrouillage optimiste).

## 6. Événements
| Événement | Publié quand | Payload | Consommateurs |
|---|---|---|---|
| `CustomerRegistered` | création du profil | `customerId`, `occurredAt` | `audit`, plus tard `accounts` (ouverture auto d'un compte courant) |
| `CustomerProfileUpdated` | PATCH réussi | `customerId`, `changedFields[]`, `occurredAt` | `audit` |

Les événements vivent dans `customers.api.events` (seul package visible par les autres modules).

## 7. Règles métier et cas limites
- Provisioning concurrent : contrainte `UNIQUE(keycloak_id)` + gestion du conflit (relire l'existant), pas de doublon.
- Un client `SUSPENDED` ou `CLOSED` reçoit `403` sur toutes les routes métier (sauf `GET /customers/me` et `GET /me`, nécessaire au front pour savoir qui est connecté).
- Le module `audit` : pour cette spec, un simple listener qui persiste `audit.audit_event(id, type, actor_id, actor_type[HUMAN|AI|SYSTEM], payload JSONB, occurred_at)` — **insertion seulement**.

- Un utilisateur sans le rôle `CUSTOMER` (conseiller, admin) n'a pas de profil client : `403` sur `/customers/me`.
- PATCH : un champ absent ou `null` est inchangé, `address` est remplacée en entier, aucun événement si rien ne change.
- Limite connue : `email`, `username` et le nom sont copiés à la création. Un changement ultérieur dans Keycloak n'est pas repris.
- Limite connue : un événement dont l'audit échoue reste dans le registre et n'est rejoué qu'au redémarrage du backend.

## 8. Exigences non fonctionnelles
- Masquage des PII dans les logs : utilitaire `shared.api.Masking` + test (dans `api`, seul package exposé : CLAUDE.md §3).
- Spring Modulith : activer l'**Event Publication Registry** (JDBC) pour ne pas perdre d'événements.

## 9. UI
- `/profile` : carte lecture + bouton « Modifier » → formulaire. États : chargement, erreur, succès.
- Lien « Gérer mon mot de passe / MFA » vers la console compte de Keycloak.

## 10. Hors périmètre
KYC (upload de pièce d'identité → SPEC documents), changement d'email/téléphone avec OTP, export et suppression RGPD.

## 11. Notes pour l'implémentation
- Le provisioning peut être un filtre ou un `AuthenticationSuccessHandler` + un résolveur `@CurrentCustomer` pour les controllers.
- Test d'intégration du provisioning concurrent : `ExecutorService` avec 10 tâches + Testcontainers.
