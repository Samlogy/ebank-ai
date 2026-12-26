# Keycloak

`ebank-realm.json` décrit le socle d'authentification (realm `ebank`, clients `ebank-bff` et `ebank-mobile`, rôles, utilisateurs de test).
Il est importé au démarrage du conteneur (`--import-realm`).

Le realm n'est importé que s'il n'existe pas encore : modifier le fichier ou `EBANK_BFF_CLIENT_SECRET` ne met pas à jour un realm déjà créé.

Les identifiants (`id`) d'`alice` et `bob` sont fixes : les données de démonstration du backend les utilisent pour créer leur historique avant leur première connexion.
Sur un realm créé avant SPEC-005, ils sont différents : recréer la base locale.

> ⚠️ L'export ci-dessous remplace `${EBANK_BFF_CLIENT_SECRET}` par le vrai secret : rétablir la variable avant de commiter.

## Authentification forte (step-up)

Le flux `browser step-up` demande un code OTP seulement si l'application envoie `acr_values=otp`.
Le jeton contient alors `acr: otp`, au lieu de `acr: password` (correspondance dans `acr.loa.map`).
À la première demande, l'utilisateur enrôle son application OTP.

Un realm créé avant SPEC-004 n'a pas ce flux : recréer la base locale.

## Mot de passe oublié

Le flux `reset password only` change le mot de passe, jamais l'OTP.
Le flux fourni par Keycloak propose aussi un nouvel OTP : l'accès à la boîte mail suffirait alors à passer le step-up.
Un client qui a perdu son application OTP doit donc passer par un administrateur.

## Réexporter le realm

Pour réexporter après des modifications faites dans la console d'admin (http://localhost:8180) :

```bash
docker compose exec keycloak /opt/keycloak/bin/kc.sh export \
  --realm ebank --users realm_file --dir /tmp/export
docker compose cp keycloak:/tmp/export/ebank-realm.json infra/keycloak/ebank-realm.json
```
