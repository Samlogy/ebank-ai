# Synthèse — SPEC-002, PR 2/2 : page profil et clôture

| | |
|---|---|
| PR | [#6](https://github.com/Samlogy/ebank-ai/pull/6), mergée (squash) dans `develop` le 25/12/2026 |
| Spec | [SPEC-002](../specs/SPEC-002-customer-profile.md), terminée avec cette PR |
| Taille | environ 750 lignes de code et de configuration, dont 260 de tests |
| Tests | 39 tests web et 107 tests backend au vert |

## 1. En bref

Le client voit son profil sur `/profile` et peut y modifier son téléphone et son adresse. Les 8 critères de SPEC-002 sont couverts.

La page a été vérifiée par des tests de composant, pas dans un navigateur. L'API, elle, a été essayée avec un vrai Keycloak.

## 2. Ce qui a été livré

| Élément | Contenu |
|---|---|
| Page `/profile` | Carte de lecture, formulaire, états de chargement, d'erreur et de succès |
| Menu | « Mon profil », visible pour les clients seulement |
| Realm Keycloak | Accès à la console compte (mot de passe, MFA) pour les utilisateurs de test |
| Dépendance | `@angular/forms`, pour Signal Forms |

## 3. Comment ça marche

```mermaid
stateDiagram-v2
    [*] --> Chargement
    Chargement --> Carte: profil reçu
    Chargement --> Erreur: échec
    Erreur --> Chargement: Réessayer
    Carte --> Formulaire: Modifier
    Formulaire --> Carte: Annuler
    Formulaire --> Carte: enregistré
    Formulaire --> Formulaire: champ invalide ou échec
    Formulaire --> Carte: client suspendu entre-temps
```

Un client suspendu voit sa carte, avec une explication et sans bouton « Modifier ».

## 4. Décisions techniques

| Sujet | Retenu | Écarté | Pourquoi |
|---|---|---|---|
| Formulaire | Signal Forms | Reactive Forms | Cohérent avec les signals du projet |
| Règles de validation | `profile-form.ts` | Dans le composant | CLAUDE.md §6 : pas de logique métier dans les composants |
| Contenu du `PATCH` | Champs modifiés seulement | Tout le formulaire | Voir §5 |
| Effacer un champ déjà rempli | Interdit, avec un message | L'envoyer vide | L'API ne sait pas effacer une valeur |
| Adresse de la console Keycloak | Constante dans le code | Nouvel endpoint backend | Suffit en local, à rendre configurable avec SPEC-019 |

## 5. Problèmes trouvés en relecture

- **Une modification faite ailleurs pouvait être annulée en silence.** Le formulaire renvoyait tous les champs. Corriger sa ville dans un onglet rétablissait donc l'ancien téléphone changé dans un autre. Seuls les champs modifiés partent maintenant, et un test le vérifie.
- **Le lien « mot de passe / MFA » ne servait à rien pour alice, bob et carla.** Importés sans les rôles de la console compte, ils n'y avaient aucun droit. Confirmé puis corrigé sur un Keycloak jetable.
- **Le focus clavier se perdait** en passant de la carte au formulaire.

À l'installation, le npm du poste (11.7.0) retirait des informations du `package-lock.json`. Utiliser la version déclarée par le projet : `npx npm@11.19.1 install`.

## 6. Dette restante de SPEC-002

| Point | Quand |
|---|---|
| Email et nom jamais resynchronisés avec Keycloak | À décider |
| Démarrage du backend entre 14,6 et 15,9 s, pour une limite de 15 s | À traiter en priorité |
| Événement d'audit en échec rejoué seulement au redémarrage | À planifier |
| Après connexion, retour toujours sur `/dashboard` | À planifier |
| Aucun test de bout en bout dans un navigateur | À planifier |

**Realm local :** il n'est pas réimporté s'il existe déjà. Les nouveaux droits n'apparaissent qu'avec un volume PostgreSQL neuf, ou en ajoutant à la main les rôles `manage-account` et `view-profile` du client `account`.

## 7. Par où commencer la lecture du code

1. [`profile-form.ts`](../../web/src/app/features/profile/profile-form.ts) : validation et calcul des champs modifiés.
2. [`profile.ts`](../../web/src/app/features/profile/profile.ts) : états de la page et erreurs du serveur.
3. [`profile.spec.ts`](../../web/src/app/features/profile/profile.spec.ts) : le comportement attendu.
