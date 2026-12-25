# Keycloak

`ebank-realm.json` décrit le socle d'authentification (realm `ebank`, clients `ebank-bff` et `ebank-mobile`, rôles, utilisateurs de test).
Il est importé au démarrage du conteneur (`--import-realm`).

Le realm n'est importé que s'il n'existe pas encore : modifier le fichier ou `EBANK_BFF_CLIENT_SECRET` ne met pas à jour un realm déjà créé.

> ⚠️ L'export ci-dessous remplace `${EBANK_BFF_CLIENT_SECRET}` par le vrai secret : rétablir la variable avant de commiter.

Pour réexporter après des modifications faites dans la console d'admin (http://localhost:8180) :

```bash
docker compose exec keycloak /opt/keycloak/bin/kc.sh export \
  --realm ebank --users realm_file --dir /tmp/export
docker compose cp keycloak:/tmp/export/ebank-realm.json infra/keycloak/ebank-realm.json
```
