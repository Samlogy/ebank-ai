# Keycloak

`ebank-realm.json` sera généré par SPEC-001 (realm `ebank`, clients `ebank-bff` et `ebank-mobile`, rôles, utilisateurs de test).
Il est importé au démarrage du conteneur (`--import-realm`).

Pour réexporter après des modifications faites dans la console d'admin (http://localhost:8180) :

```bash
docker compose exec keycloak /opt/keycloak/bin/kc.sh export \
  --realm ebank --users realm_file --dir /tmp/export
docker compose cp keycloak:/tmp/export/ebank-realm.json infra/keycloak/ebank-realm.json
```
