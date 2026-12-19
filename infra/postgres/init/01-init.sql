-- Exécuté une seule fois, à la création du volume pg-data.
-- Mots de passe de DEV uniquement (en K3s : Vault + External Secrets).

CREATE USER keycloak WITH PASSWORD 'keycloak';
CREATE DATABASE keycloak OWNER keycloak;

\connect ebank
CREATE EXTENSION IF NOT EXISTS vector;   -- pgvector pour le RAG (SPEC-009)
CREATE EXTENSION IF NOT EXISTS pg_trgm;  -- recherche textuelle floue (filtres, recherche hybride)
