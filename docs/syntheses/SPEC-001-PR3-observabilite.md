# Synthèse — SPEC-001, PR 3/3 : observabilité et clôture

| | |
|---|---|
| PR | [#3](https://github.com/Samlogy/ebank-ai/pull/3), mergée (squash) dans `develop` le 25/12/2026 |
| Spec | [SPEC-001](../specs/SPEC-001-project-setup.md), terminée avec cette PR |
| Taille | 10 fichiers |
| Tests | 64 tests backend au vert, plus une vérification réelle dans Grafana |

## 1. En bref

Chaque appel à l'API peut maintenant être suivi dans Grafana, de la requête HTTP jusqu'à Redis. L'export s'active à la demande, pour ne pas consommer 1 Go de RAM au quotidien.

C'est la dernière partie de SPEC-001 : ses 10 critères d'acceptation sont remplis.

## 2. Ce qui a été livré

| Élément | Contenu |
|---|---|
| Profil Spring `obs` | Export des traces et des métriques en OTLP |
| `ObservabilityTest` | Vérifie qu'une trace de `/api/v1/me` part bien, sans donnée personnelle |
| `compose.yaml` | Grafana et son collecteur accessibles depuis la machine seulement |
| [ADR-0004](../adr/0004-bff-authentication.md) | Précision sur l'ID token au logout |
| README | Démarrage avec ou sans observabilité |

## 3. Comment ça marche

```mermaid
flowchart LR
    N["Navigateur ou mobile"] --> B["Backend<br/>profil obs"]
    B -- "OTLP, port 4318" --> C["Collecteur"]
    subgraph L["Conteneur grafana/otel-lgtm"]
        C --> T[("Tempo<br/>traces")]
        C --> P[("Prometheus<br/>métriques")]
        T --> G["Grafana, port 3000"]
        P --> G
    end
```

| Mode | Commande backend | Export |
|---|---|---|
| Quotidien | `./mvnw spring-boot:run` | Aucun |
| Observabilité | `./mvnw spring-boot:run -Dspring-boot.run.profiles=obs` | Traces et métriques |

En mode observabilité, lancer d'abord `docker compose --profile core --profile obs up -d`.

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Activation | Profil `obs` séparé | Export toujours actif | Pas d'erreurs d'export quand Grafana est éteint, 1 Go de RAM économisé |
| Métriques | Poussées en OTLP | Collectées sur `/actuator/prometheus` | Un seul canal, et l'endpoint reste réservé à `ADMIN` |
| Échantillonnage | 100 % des requêtes | Une partie seulement | Peu de trafic en local ; à réduire en production |
| Test automatique | Collecteur simulé | Vrai Grafana en CI | Rapide et léger ; l'affichage a été vérifié à la main |
| Accès à Grafana | `127.0.0.1` seulement | Toutes les interfaces | Grafana se lit sans mot de passe |
| Journaux dans Loki | Reportés | Export dès maintenant | Demande une dépendance de plus, non exigée par la spec |

## 5. Problèmes trouvés en relecture

- **Grafana était lisible depuis le réseau local, sans mot de passe.** Ses ports sont maintenant limités à la machine.
- **Le test laissait une erreur dans les journaux** : l'export des métriques continuait après l'arrêt du collecteur simulé. Il est désactivé dans ce test.

## 6. Mesures

| Exigence | Limite | Mesuré |
|---|---|---|
| Démarrage du backend, conteneurs déjà prêts | 15 s | 14,7 s puis 12,9 s |
| Mémoire du backend | 512 Mo | 380 Mo |

## 7. Bilan de SPEC-001

```mermaid
flowchart LR
    P1["PR 1<br/>Backend + Keycloak"] --> P2["PR 2<br/>Web Angular"] --> P3["PR 3<br/>Observabilité"] --> S["SPEC-002<br/>Profil client"]
```

| Critères | Livrés par |
|---|---|
| AC-1, 2, 5, 6, 7, 9 | [PR 1](SPEC-001-PR1-backend-keycloak.md) |
| AC-3, 4, 8 | [PR 2](SPEC-001-PR2-web-angular.md) |
| AC-10 | PR 3 |

### Dette restante

| Point | Quand |
|---|---|
| Démarrage proche de la limite de 15 s | À surveiller à chaque nouveau module |
| Les traces contiennent le chemin des URL : ne jamais y mettre d'IBAN | SPEC-003 |
| Comptes de test dans le realm, secret du BFF avec une valeur par défaut | SPEC-019 |
| `MaxRAMPercentage=75` à appliquer dans l'image du conteneur | SPEC-019 |
| PostgreSQL, Redis et Keycloak exposés au réseau local avec des mots de passe de dev | À décider |
| Aucun test de bout en bout automatisé dans la CI | À planifier |
| Réponse à un JWT quand Keycloak est indisponible, non testée | À planifier |
