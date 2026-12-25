# SPEC-019 — Déploiement K3s, GitOps, secrets et observabilité

| Champ | Valeur |
|---|---|
| Statut | Ready |
| Module(s) | `infra/`, CI |
| Phase / semaine | Phase 1 / S8 |
| Implémenté par | Mixte : 🧠 Helm et ArgoCD (à apprendre), Claude : Dockerfiles, CI, manifestes de base |
| Dépend de | toutes les specs précédentes |
| ADR liés | 0011 (à écrire : GitOps et gestion des secrets) |

## 1. Contexte et objectif
Déployer NovaBank sur K3s (laptop) comme en entreprise : images construites en CI, déploiement **GitOps** par ArgoCD,
secrets dans **Vault**, observabilité complète, deux environnements (`staging` ← `develop`, `prod` ← `master`).

## 2. User stories
- En tant que **développeur**, je veux qu'un merge sur `develop` se retrouve déployé en staging sans commande manuelle.
- En tant que **développeur**, je veux voir traces, logs, métriques et coût IA dans Grafana.

## 3. Critères d'acceptation

### Images
- [ ] **AC-1** — Backend : image construite avec `./mvnw spring-boot:build-image` (buildpacks, utilisateur non root) ; web : build Angular servi par `nginx-unprivileged` avec la config SPA.
- [ ] **AC-2** — CI : sur `develop` et `master`, les images sont poussées sur **GHCR** taguées `sha-<commit>` ; le workflow met à jour le tag dans `infra/helm/ebank/values-<env>.yaml` par un commit automatique.

### Helm (`infra/helm/ebank`)
- [ ] **AC-3** — Chart unique : `backend` (Deployment, Service, probes `liveness`/`readiness` d'Actuator, `resources` requests/limits, `MaxRAMPercentage`), `web`, Ingress Traefik (`ebank.localhost`, `auth.localhost`), ConfigMap applicative.
- [ ] **AC-4** — `values-staging.yaml` et `values-prod.yaml` ; `helm lint` et `helm template` passent en CI.

### Dépendances (namespace `platform`)
- [ ] **AC-5** — PostgreSQL via l'opérateur **CloudNativePG** (image avec pgvector, 1 instance, sauvegarde documentée) ; Redis (StatefulSet simple) ; Keycloak (Deployment + import du realm depuis un ConfigMap) ; SeaweedFS.

### GitOps
- [ ] **AC-6** — ArgoCD installé ; motif **app of apps** dans `infra/argocd/` ; applications `ebank-staging` (suit `develop`) et `ebank-prod` (suit `master`), sync automatique avec `selfHeal` et `prune` en staging, sync **manuelle** en prod.
- [ ] **AC-7** — Un merge sur `develop` déclenche, sans action manuelle : CI → image → commit du tag → ArgoCD déploie en staging.

### Secrets
- [ ] **AC-8** — Vault (mode dev pour le laptop, documenté comme tel) + **External Secrets Operator** : mot de passe BDD, secret client Keycloak, clé API LLM, clés VAPID. **Aucun secret** dans Git ni dans les values Helm.

### Observabilité (namespace `observability`)
- [ ] **AC-9** — Grafana LGTM déployé ; le backend envoie traces, métriques et logs en OTLP.
- [ ] **AC-10** — Tableau de bord « NovaBank » versionné en JSON : requêtes/s, latence p95 par endpoint, erreurs, virements exécutés/rejetés, et **IA** (tokens, coût par jour, latence, taux de refus, appels de tools).
- [ ] **AC-11** — Une trace de bout en bout est visible pour un message de chat : HTTP/WebSocket → agent → tool → base → LLM.

### Ressources
- [ ] **AC-12** — `docs/k3s-runbook.md` : installation, déploiement, mise à jour, rollback ArgoCD, dépannage, et **budget RAM mesuré** (`kubectl top`). Avec 12 Go : un seul environnement actif à la fois (l'autre à `replicas: 0`).

## 4. Arborescence attendue
```
infra/
├── helm/ebank/              # Chart.yaml, templates/, values.yaml, values-staging.yaml, values-prod.yaml
├── platform/                # cnpg-cluster.yaml, redis.yaml, keycloak.yaml, seaweedfs.yaml
├── argocd/                  # root-app.yaml, apps/ebank-staging.yaml, apps/ebank-prod.yaml, apps/platform.yaml
├── secrets/                 # ClusterSecretStore, ExternalSecret (références Vault, pas de valeurs)
└── observability/           # lgtm.yaml, dashboards/novabank.json
```

## 5. Modèle de données
Aucun.

## 6. Événements
Aucun.

## 7. Règles métier et cas limites
- ArgoCD **tire** depuis GitHub : pas besoin d'exposer le laptop.
- Les images GHCR peuvent être publiques (projet portfolio) pour éviter un secret de pull.

## 8. Exigences non fonctionnelles
Tout le cluster (une seule app ebank active + platform + ArgoCD + observabilité) tient dans ~6–7 Go.

## 9. UI
Aucune. Captures d'écran (ArgoCD, Grafana) dans le README pour le portfolio.

## 10. Hors périmètre
Cloud public, multi-nœuds, service mesh, autoscaling.

## 11. Notes pour l'implémentation
- K3s utilise containerd : grâce à GHCR, aucun import d'image manuel.
- Fin de phase 1 : PR `develop` → `master`, puis `git branch arch/01-modular-monolith master` et tag `v1.0`.
