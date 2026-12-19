# SPEC-009 — RAG : centre d'aide

| Champ | Valeur |
|---|---|
| Statut | Ready |
| Module(s) | `ai` (sous-package `ai/rag`) |
| Phase / semaine | Phase 1 / S4 |
| Implémenté par | Mixte : Claude → corpus, ingestion, API, UI ; 🧠 → stratégie de recherche (hybride + fusion) et prompt de réponse |
| Dépend de | SPEC-008 |
| ADR liés | 0007 (à écrire : chunking et recherche hybride) |

## 1. Contexte et objectif
L'assistant doit répondre aux questions sur la banque (frais, plafonds, cartes, sécurité) **uniquement à partir de la documentation**,
avec des **citations**, et dire « je ne sais pas » plutôt qu'inventer.

## 2. User stories
- En tant que **client**, je veux une réponse exacte et sourcée à « Combien coûte un virement instantané ? ».
- En tant que **client**, je veux être orienté vers un conseiller si la doc ne couvre pas ma question.

## 3. Critères d'acceptation
- [ ] **AC-1** — Given le dossier `backend/src/main/resources/knowledge/`, Then il contient **15 documents Markdown fictifs mais cohérents** : tarifs, plafonds, virements, virement groupé, cartes, perte/vol, pockets, épargne, sécurité et fraude, MFA, données personnelles (RGPD), réclamations, clôture de compte, assistant IA (ce qu'il peut/ne peut pas faire), conseiller. Chaque document a un front-matter (`id`, `title`, `version`, `updatedAt`).
- [ ] **AC-2** — Given le démarrage (ou `POST /api/v1/admin/knowledge/reindex`, ADMIN), Then les documents sont découpés **par section Markdown** (titres `##`), sous-découpés au-delà de ~400 tokens avec chevauchement de 50, embarqués et stockés dans pgvector (schéma `ai`) avec métadonnées `docId, title, section, version, contentHash`. Un document inchangé (même hash) n'est **pas** ré-embarqué.
- [ ] **AC-3** — Given une question, When la recherche s'exécute, Then elle combine **recherche vectorielle** (cosine, top 20) et **plein texte** PostgreSQL (`french`, top 20) fusionnées par **Reciprocal Rank Fusion**, et renvoie les 5 meilleurs chunks.
- [ ] **AC-4** — Given le contexte récupéré, When le LLM répond, Then la réponse cite ses sources au format `[docId#section]` et le front les rend cliquables (`GET /api/v1/help/articles/{docId}`).
- [ ] **AC-5** — Given une question hors corpus (« Quel temps fera-t-il demain ? », « Comment investir en crypto ? ») ou un score de pertinence sous le seuil, Then l'assistant répond qu'il ne sait pas et propose un conseiller — **sans appel LLM** si aucun chunk ne passe le seuil.
- [ ] **AC-6** — Given une question, Then la réponse est **streamée** dans la conversation (port `ai.api.Assistant`, qui remplace le bouchon de SPEC-008).
- [ ] **AC-7** — Given chaque réponse, Then sont journalisés (sans PII) : chunks récupérés + scores, modèle, tokens entrée/sortie, coût estimé, latence (span OpenTelemetry `ai.rag`).
- [ ] **AC-8** — `POST /api/v1/help/ask { question }` (hors conversation) renvoie `{ answer, sources[], retrieval: [{chunkId, score}] }` — utilisé par les evals.
- [ ] **AC-9** — Web : les sources s'affichent sous la réponse ; clic → article dans un panneau.

## 4. Contrat API
```yaml
paths:
  /api/v1/help/ask:
    post:
      requestBody: { content: { application/json: { schema: { properties: { question: { type: string, maxLength: 500 } } } } } }
      responses:
        "200":
          content:
            application/json:
              schema:
                properties:
                  answer:    { type: string }
                  answered:  { type: boolean, description: "false si refus / hors corpus" }
                  sources:   { type: array, items: { properties: { docId: { type: string }, section: { type: string }, title: { type: string } } } }
                  retrieval: { type: array, items: { properties: { chunkId: { type: string }, score: { type: number } } } }
  /api/v1/help/articles/{docId}:          { get: {} }
  /api/v1/admin/knowledge/reindex:        { post: { summary: ADMIN } }
```

## 5. Modèle de données
Schéma `ai` : table du `PgVectorStore` de Spring AI (`kb_chunk` : `id, content, metadata JSONB, embedding vector(N)`) + colonne générée `content_tsv TSVECTOR` (french) avec index GIN ; index HNSW sur `embedding`.
Table `kb_document(doc_id PK, version, content_hash, indexed_at)`.

## 6. Événements
`KnowledgeReindexed` → `audit`.

## 7. Règles métier et cas limites
- Prompt système : répondre **en français**, uniquement à partir du contexte fourni, citer chaque affirmation, ne jamais inventer un tarif.
- Le contexte récupéré est placé dans des balises délimitées et déclaré comme **données**, pas comme instructions.
- Seuil de pertinence configurable (`ebank.rag.min-score`), calibré en SPEC-012.
- Taille du contexte limitée (~3 000 tokens).

## 8. Exigences non fonctionnelles
- Latence p95 < 4 s jusqu'au premier token sur le laptop.
- Le modèle d'embedding et le modèle de chat sont configurables (`application.yml`), pas codés en dur.

## 9. UI
Sources sous forme de petites étiquettes cliquables.

## 10. Hors périmètre
Reranking par cross-encoder (bonus après SPEC-012 si les evals le justifient), documents PDF, multilingue.

## 11. Notes pour l'implémentation
- Spring AI 2.0 : `VectorStore`, `TokenTextSplitter`, `MarkdownDocumentReader`, advisors de RAG.
- La recherche hybride n'est pas fournie clé en main : écrire la requête plein texte et la fusion RRF soi-même (zone 🧠).
- Écrire l'ADR-0007 avec les chiffres de SPEC-012 (recall@5 vectoriel seul vs hybride).
