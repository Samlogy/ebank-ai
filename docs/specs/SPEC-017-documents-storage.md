# SPEC-017 — Documents et stockage (S3, KYC)

| Champ | Valeur |
|---|---|
| Statut | Ready |
| Module(s) | `documents`, `customers` (statut KYC) |
| Phase / semaine | Phase 1 / S7 |
| Implémenté par | Claude |
| Dépend de | SPEC-002, SPEC-011 (validation KYC par le conseiller) |
| ADR liés | 0010 (à écrire : URLs pré-signées) |

## 1. Contexte et objectif
Téléverser et télécharger des fichiers **sans faire transiter les octets par le backend** (URLs pré-signées vers un stockage S3),
en toute sécurité. Premier usage : le **KYC** (pièce d'identité + justificatif de domicile) ; second : pièces jointes du chat.

## 2. User stories
- En tant que **client**, je veux envoyer ma pièce d'identité et mon justificatif de domicile pour valider mon compte.
- En tant que **client**, je veux joindre un fichier dans le chat.
- En tant que **conseiller**, je veux consulter les documents KYC et les valider ou les refuser.

## 3. Critères d'acceptation
- [ ] **AC-1** — Given `docker compose --profile storage up -d`, Then un bucket privé `ebank-documents` est créé au démarrage du backend s'il n'existe pas, avec la configuration CORS autorisant `PUT` depuis `http://localhost:4200`.
- [ ] **AC-2** — Given `POST /api/v1/documents/upload-requests { type, fileName, contentType, sizeBytes }`, Then validation (types autorisés : `application/pdf`, `image/jpeg`, `image/png` ; max **10 Mo**), création d'un `Document` `PENDING_UPLOAD` et réponse avec une **URL PUT pré-signée** valable 5 min.
- [ ] **AC-3** — Given la clé de l'objet, Then elle vaut `{customerId}/{type}/{documentId}` — le nom de fichier d'origine n'est jamais utilisé comme clé (stocké seulement en métadonnée, nettoyé).
- [ ] **AC-4** — Given `POST /api/v1/documents/{id}/complete`, Then le backend vérifie l'existence de l'objet, la taille, et les **octets magiques** (les premiers octets correspondent bien au type déclaré) → `AVAILABLE`, sinon `REJECTED` + suppression de l'objet.
- [ ] **AC-5** — Given `GET /api/v1/documents/{id}/download-url`, Then une URL GET pré-signée valable **60 s** est renvoyée, seulement au propriétaire (ou au conseiller autorisé, audité).
- [ ] **AC-6** — Given les deux documents KYC `AVAILABLE`, Then le client passe en `kycStatus = PENDING` et la demande apparaît dans le back-office conseiller (onglet KYC).
- [ ] **AC-7** — Given un conseiller, When il valide ou refuse (`reason` obligatoire si refus), Then `KycStatusChanged` est publié (`VERIFIED` / `REJECTED`) et le client est notifié.
- [ ] **AC-8** — Given un document `PENDING_UPLOAD` non complété après 1 h, Then une tâche planifiée le passe en `EXPIRED` et supprime l'objet éventuel.
- [ ] **AC-9** — Given une pièce jointe de chat, Then le message de conversation référence le `documentId` (type `CHAT_ATTACHMENT`).
- [ ] **AC-10** — Web : composant d'upload réutilisable (glisser-déposer, barre de progression, validation côté client), page `/profile/kyc`, aperçu dans le back-office.

## 4. Contrat API
```yaml
paths:
  /api/v1/documents/upload-requests:      { post: {} }
  /api/v1/documents/{id}/complete:        { post: {} }
  /api/v1/documents/{id}/download-url:    { get: {} }
  /api/v1/documents:                      { get: { parameters: [type] } }
  /api/v1/advisor/kyc-requests:           { get: {} }
  /api/v1/advisor/kyc-requests/{customerId}/decision: { post: {} }
components:
  schemas:
    UploadRequestResponse:
      properties:
        documentId: { type: string, format: uuid }
        uploadUrl:  { type: string }
        expiresAt:  { type: string, format: date-time }
        requiredHeaders: { type: object, additionalProperties: { type: string } }
```

## 5. Modèle de données
Schéma `documents` : `document(id, customer_id, type [KYC_ID, KYC_PROOF_OF_ADDRESS, CHAT_ATTACHMENT, STATEMENT], object_key UNIQUE, original_file_name, content_type, size_bytes, sha256, status [PENDING_UPLOAD, AVAILABLE, REJECTED, EXPIRED], created_at, completed_at)`.

## 6. Événements
`DocumentUploaded`, `DocumentRejected`, `KycSubmitted`, `KycStatusChanged` → `customers`, `notifications`, `audit`.

## 7. Règles métier et cas limites
- Client S3 : AWS SDK for Java v2 (`S3Client`, `S3Presigner`) avec `endpointOverride` et path-style vers SeaweedFS.
- La signature de l'URL PUT inclut `Content-Type` et `Content-Length` : un fichier plus gros est refusé par le stockage.
- Documents KYC : jamais exposés au LLM.

## 8. Exigences non fonctionnelles
Test d'intégration avec un conteneur S3 (Testcontainers + image SeaweedFS ou LocalStack).

## 9. UI
Progression d'upload via `HttpClient` avec `reportProgress`.

## 10. Hors périmètre
Antivirus (fonction serverless, phase 3), relevés PDF générés, chiffrement côté client.

## 11. Notes pour l'implémentation
ADR-0010 : pourquoi des URLs pré-signées plutôt qu'un upload via le backend (RAM, bande passante, sécurité).
