# Avis Stades

Application web progressive (PWA) qui rassemble les expériences des supporters dans les stades de football :
coût du déplacement par poste, notes par critère, commentaire et photos, avec modération.

## Organisation du dépôt

| Dossier | Contenu |
| --- | --- |
| `backend/` | API Spring Boot 4.1 (Java 25, Maven), monolithe modulaire vérifié par Spring Modulith |
| `frontend/` | PWA Angular 22 (Tailwind CSS 4, Vitest) |

L'API servira la PWA compilée sur la même origine : le projet se déploie en un seul livrable.

### Modules applicatifs

`users` · `stadiums` · `reviews` · `moderation` · `statistics` · `notifications` · `photos`

Un module n'utilise un autre module que par son API publique ou en écoutant ses événements.
`ModularityTests` fait échouer le build dès qu'un module accède à l'intérieur d'un autre.

## Branches et versions

| Branche | Rôle |
| --- | --- |
| `develop` | Branche par défaut, déployée en recette |
| `main` | Production |

Chaque ticket part de `develop` sur une branche courte et y revient par une pull request fusionnée en squash.
Le titre de la pull request devient le message du commit : une ligne au format Conventional Commits qui cite son
ticket, par exemple `feat: submit a review (#15)`. Une vérification de la CI refuse tout autre format.

Une release suit ces étapes :

1. une pull request de `develop` vers `main`, intitulée `build(release): X.Y.Z` (type masqué dans le CHANGELOG)
   et fusionnée par un commit de fusion ;
2. release-please ouvre sur `main` une pull request qui fixe la version et complète le `CHANGELOG.md` ;
   sa fusion crée le tag `vX.Y.Z` et la release GitHub ;
3. une pull request ouverte automatiquement de `main` vers `develop` passe `develop` à la version de développement
   suivante (`X.Y+1.0-SNAPSHOT`) ; le workflow active sa fusion automatique par commit de fusion, qui a lieu dès
   que les vérifications sont vertes.

Toutes les autres pull requests vers `develop` se fusionnent en squash. Le bouton de GitHub retient la dernière
méthode utilisée : après une release, vérifier qu'il affiche bien « Squash and merge », ou fusionner en ligne de
commande avec `gh pr merge <numéro> --squash`.

Les étapes 2 et 3 utilisent le secret `RELEASE_PLEASE_TOKEN` : un jeton fine-grained limité au dépôt, avec les permissions
Contents, Issues, Pull requests et Workflows en lecture et écriture. Il expire et doit être renouvelé.

Les deux branches exigent une pull request dont toutes les vérifications de la CI sont vertes.
Le choix de ce modèle est expliqué dans [l'ADR 0001](documentation/adr/0001-branching-and-release-model.md).

## Prérequis

- JDK 25
- Node.js 24 (voir `.nvmrc` ; `nvm use` sélectionne la bonne version)
- Un moteur Docker (Docker Desktop, OrbStack ou Colima), nécessaire aux tests d'intégration
- `cwebp`, sauf sous Linux x64 où il est livré avec l'application : `brew install webp` sur Mac

Maven n'a pas besoin d'être installé : le backend embarque le Maven Wrapper.

## Compiler et tester

```bash
cd backend
./mvnw verify
```

```bash
cd frontend
npm ci
npm run build
npm test -- --watch=false
```

### Construire le livrable unique

L'API sert la PWA compilée ([ADR 0002](documentation/adr/0002-single-deployable.md)). Le profil Maven `frontend`
installe Node, construit la PWA et l'embarque dans le jar :

```bash
cd backend
./mvnw -Pfrontend package
```

Le jar `backend/target/avis-stades.jar` contient l'API et la PWA. Une fois les services démarrés
(voir « Lancer en local »), il se lance avec :

```bash
java -jar backend/target/avis-stades.jar --spring.profiles.active=local
```

### Test de fumée

Le test de fumée Playwright vérifie, sur le livrable lancé, que la PWA lit le catalogue des stades dans l'API,
que le lien d'évitement fonctionne et qu'axe ne relève aucune violation WCAG A ou AA. Avec l'application lancée
sur http://localhost:8080/avis-stades/ :

```bash
cd frontend
npx playwright install chromium
npm run e2e
```

La variable `E2E_BASE_URL` permet de viser une autre adresse. Le test lit les avis de démonstration : l'application doit
être lancée avec le profil `local` ou `recette`, ou avec la variable
`SPRING_FLYWAY_LOCATIONS=classpath:db/migration,classpath:db/demo`.

### Mesure de vitesse

Le script `frontend/e2e/stadium-page-speed.mjs` ouvre la fiche d'un stade trois fois, sur un téléphone simulé en 4G lente
et sans cache. Il échoue si les notes mettent 2 s ou plus à s'afficher (médiane), ou si la page pèse 1 Mo ou plus :

```bash
cd frontend
node e2e/stadium-page-speed.mjs
```

Une autre adresse peut être donnée en argument.

### Test de charge

Le script k6 `infra/load/stadium-search.js` simule 200 utilisateurs qui cherchent un stade pendant une minute. Il échoue
si le 95e centile dépasse 800 ms ou si plus de 1 % des requêtes échouent. Avec l'application lancée sur le port 8080 :

```bash
docker run --rm -i -e BASE_URL=http://host.docker.internal:8080/avis-stades grafana/k6:2.4.0 run - < infra/load/stadium-search.js
```

Sur macOS, avec Colima, quelques connexions peuvent expirer (`dial: i/o timeout`) au démarrage des 200 utilisateurs : elles
viennent du réseau de Docker, pas de l'application.

Ne pas viser la recette sans avoir vérifié les conditions de l'hébergeur : son instance est petite et partagée.

### Intégration continue

Chaque pull request et chaque push sur `develop` ou `main` déclenchent les vérifications suivantes, qui tournent aussi chaque nuit :

| Vérification | Contenu |
| --- | --- |
| Backend | `./mvnw verify` : tests JUnit, Testcontainers, frontières des modules, couverture JaCoCo |
| Frontend | tests Vitest avec couverture, build de production |
| SonarQube Cloud | qualité, duplication et couverture du code, porte qualité |
| CodeQL | analyse de sécurité du code Java et TypeScript |
| Dependency review | refus d'une dépendance ajoutée avec une faille haute ou critique (pull requests) |
| Smoke test | livrable unique lancé sur PostGIS, parcours Playwright et contrôle d'accessibilité axe |

Les rapports de couverture sont générés en local par les mêmes commandes : `backend/target/site/jacoco/`
et `frontend/coverage/` (`npm test -- --watch=false --coverage`).

### Tests du backend avec Colima

Testcontainers cherche Docker sur `/var/run/docker.sock`, qui pointe sur macOS vers `~/.docker/run/docker.sock`.
Avec Colima, relier une fois pour toutes ce chemin au socket de Colima (sans Docker Desktop installé) :

```bash
mkdir -p ~/.docker/run && ln -sf ~/.colima/default/docker.sock ~/.docker/run/docker.sock
```

Les tests fonctionnent ensuite depuis le terminal comme depuis l'IDE, sans variable d'environnement.

## Lancer en local

### 1. Démarrer les services

Le dossier `infra/` décrit les services dont l'application a besoin :

| Service | Rôle | Adresse sur le poste |
| --- | --- | --- |
| PostgreSQL 17 + PostGIS 3.6 | Base de données | `localhost:5432` |
| Garage | Stockage des photos, compatible S3 | `http://localhost:3900` |
| Mailpit | Capture des e-mails envoyés | SMTP `localhost:1025`, interface http://localhost:8025 |

Au premier lancement, copier le fichier d'exemple des variables (le fichier `.env` n'est jamais versionné ;
ses valeurs sont réservées au poste local et ne doivent pas être réutilisées ailleurs) :

```bash
cp infra/.env.example infra/.env
```

Puis démarrer les services :

```bash
docker compose -f infra/docker-compose.yml up -d
```

Le conteneur `garage-init` prépare le stockage puis s'arrête : il crée le bucket des photos et sa clé d'accès.
`docker compose -f infra/docker-compose.yml ps -a` doit montrer `postgres` et `mailpit` en état `healthy`,
`garage` en état `Up` et `garage-init` en état `Exited (0)`.

Pour arrêter les services :

```bash
docker compose -f infra/docker-compose.yml down
```

Ajouter `-v` à cette commande supprime aussi les données, pour repartir d'une base et d'un stockage vides.

### 2. Lancer l'API

```bash
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Le profil `local` lit `infra/.env` et se connecte aux services ci-dessus.
L'application vit sous le chemin `/avis-stades`, en local comme en recette : l'API répond sur
http://localhost:8080/avis-stades/api et http://localhost:8080/avis-stades/actuator/health doit renvoyer le statut `UP`.

Dans IntelliJ IDEA, lancer `AvisStadesApplication` avec le profil actif `local`.

### 3. Lancer la PWA

```bash
cd frontend
npm start
```

La PWA est alors disponible sur http://localhost:4200/avis-stades/, avec rechargement à chaque modification. Elle transmet
les appels `/avis-stades/api` et `/avis-stades/actuator` à l'API lancée à l'étape 2 (`frontend/proxy.conf.json`).

## Compléter le catalogue des stades

Le catalogue est livré par les migrations Flyway et complété au fil du temps (ADR 0012). Pour ajouter un stade, créer une
**nouvelle** migration `backend/src/main/resources/db/migration/V{n}__add_{stade}.sql`, avec le numéro qui suit la
dernière ; une migration déjà déployée ne se modifie jamais.

```sql
INSERT INTO stadium (slug, name, city, country, other_names, capacity, location) VALUES
    ('stade-armand-cesari', 'Stade Armand-Cesari', 'Furiani', 'FR', 'Bastia', NULL,
     ST_SetSRID(ST_MakePoint(9.44276, 42.65140), 4326)::geography);

INSERT INTO club (name, short_names, stadium_id)
SELECT 'SC Bastia', 'SCB', id FROM stadium WHERE slug = 'stade-armand-cesari';
```

- `slug` : le nom en minuscules, sans accents, séparé par des tirets ; il sert d'adresse et ne change plus. S'il existe déjà,
  ajouter la ville (`stade-municipal-beauvais`).
- `name` : le nom d'usage ; `city` : la ville en français. Les autres noms (sponsor, ancien nom, nom local de la ville)
  vont dans `other_names`, les sigles du club dans `short_names` : ils servent seulement à la recherche.
  Un stade que le club a quitté n'est pas un autre nom du nouveau : c'est un autre stade.
- `ST_MakePoint` prend la **longitude** puis la latitude. `other_names`, `capacity`, `location` et le club sont facultatifs.
- Pour un nouveau pays, l'ajouter d'abord à `country`, puis donner ses limites géographiques dans `StadiumDataTests`.
- Un club qui déménage se corrige par un `UPDATE` de son `stadium_id`. Un stade n'est jamais supprimé.

Vérifier ensuite avec `./mvnw test -Dtest='Stadium*Tests'`.

## Photos des stades

Un administrateur ajoute, corrige ou retire la photo d'un stade depuis « Administration », onglet « Stades », ou depuis la fiche
du stade ([ADR 0018](documentation/adr/0018-stadium-photos.md)). Il faut une photo horizontale d'au moins 1 200 pixels de large, son
auteur et sa licence ; pour une photo du domaine public ou sous licence Creative Commons, l'adresse de la page où elle se trouve.
L'application ne vérifie pas les droits : la photo d'un stade récent peut aussi demander l'accord de son architecte.

## Avis de démonstration

Les profils `local` et `recette` chargent des avis fictifs sur cinq stades, chacun signalé par « Avis de démonstration »
(`backend/src/main/resources/db/demo/R__demo_reviews.sql`). La configuration par défaut ne les charge pas. Flyway rejoue le
script dès qu'il change : il supprime et recrée seulement les avis fictifs. Ne pas supprimer ce fichier : une base qui l'a
déjà reçu ne démarrerait plus. Choix et limites : [ADR 0013](documentation/adr/0013-reviews-and-precomputed-averages.md).

## Rattrapages planifiés

Cinq tâches rattrapent les événements perdus, au démarrage et chaque nuit, à l'heure du serveur :

- 3 h 30, `app.reviews.cleanup-cron` : suppression des avis dont le compte n'existe plus
  ([ADR 0014](documentation/adr/0014-submitting-a-review.md)) ;
- 3 h 45, `app.moderation.cleanup-cron` : signalements et décisions d'un compte supprimé détachés de lui, signalements et
  motivations d'un avis effacé supprimés ([ADR 0015](documentation/adr/0015-reporting-a-review.md),
  [ADR 0016](documentation/adr/0016-handling-reports.md)) ;
- 3 h 50, `app.stadiums.cleanup-cron` : changements de photos de stades d'un compte supprimé détachés de lui
  ([ADR 0018](documentation/adr/0018-stadium-photos.md)) ;
- 4 h, `app.statistics.cron` : recalcul des moyennes ([ADR 0013](documentation/adr/0013-reviews-and-precomputed-averages.md)) ;
- 4 h 15, `app.photos.cleanup-cron` : effacement des photos de plus d'un jour qu'aucun avis ni aucun stade n'utilise
  ([ADR 0017](documentation/adr/0017-review-photos.md)).

Chaque matin à 8 h, heure de Paris (`app.moderation.alert-cron`), les modérateurs et administrateurs reçoivent un e-mail si des
avis signalés attendent une décision. Rien ne part si l'application est arrêtée à cette heure.

## Recette

La recette tourne sur Clever Cloud, en région Paris, à l'adresse https://recette.alexandrepy.fr/avis-stades/
([ADR 0006](documentation/adr/0006-hosting-on-clever-cloud.md)).

- **Déploiement à la demande** : la recette n'est pas mise à jour à chaque fusion. Pour y déployer `develop`,
  lancer le workflow « Deploy recette » (onglet Actions de GitHub, « Run workflow » sur `develop`) ou
  `gh workflow run "Deploy recette" --ref develop`. Il refuse un commit dont la CI n'est pas verte, attend la
  sonde de santé puis lance le test de fumée sur l'URL publique.
- **Arrêt le soir** : le workflow « Recette power » arrête la recette chaque soir à 19 h UTC. Pour la relancer,
  exécuter ce workflow avec l'action `start` ou lancer un déploiement.
- **Profil Spring** : `recette`, qui lit les variables `POSTGRESQL_ADDON_*` fournies par l'add-on PostgreSQL.
- **E-mails** : envoyés par le relais SMTP de Brevo (société française, données dans l'UE). Variables de
  l'application Clever Cloud : `MAIL_USERNAME` et `MAIL_PASSWORD` (identifiant et clé SMTP Brevo),
  `APP_MAIL_FROM` (expéditeur validé chez Brevo, au nom de l'association, par exemple
  `Les Nomades du Ballon - Avis Stades <no-reply@alexandrepy.fr>`) et
  `APP_BASE_URL` (`https://recette.alexandrepy.fr/avis-stades`, base des liens envoyés par e-mail).
  Les e-mails sont en texte brut : ils ne portent pas de pixel de suivi. À la première réception en recette,
  vérifier que le lien de confirmation pointe directement vers l'application et non vers une redirection Brevo.
  En local, Mailpit capture les e-mails : http://localhost:8025. Choix et limites : [ADR 0007](documentation/adr/0007-account-registration-safeguards.md).
- **Clé des codes à usage unique** : variable `ONE_TIME_CODE_KEY` de l'application Clever Cloud, à créer
  **avant le premier déploiement** qui contient la double authentification (sinon l'application refuse de
  démarrer). Valeur aléatoire d'au moins 32 caractères, propre à chaque environnement, par exemple tirée par
  `openssl rand -base64 48`. La changer invalide seulement les codes en cours. Choix et limites :
  [ADR 0009](documentation/adr/0009-second-factor-for-staff.md).
- **Photos** : rangées dans un add-on Cellar, à créer une fois par environnement ([ADR 0017](documentation/adr/0017-review-photos.md)).
  Sans lui, l'application fonctionne, mais refuse les avis avec photos et les photos de stades.
  1. Dans la console Clever Cloud, créer un add-on « Cellar S3 storage » en région Paris et le lier à l'application : elle reçoit
     `CELLAR_ADDON_HOST`, `CELLAR_ADDON_KEY_ID` et `CELLAR_ADDON_KEY_SECRET`.
  2. Dans l'add-on, créer un bucket privé, au nom unique, par exemple `avis-stades-recette-photos`. Un bucket ne sert qu'à un
     environnement : le nettoyage de chaque nuit y efface les photos que sa base ne connaît pas.
  3. Donner ce nom à la variable `PHOTO_BUCKET` de l'application, puis redéployer. Le journal ne doit plus contenir « No object
     storage is set up ».
- **Programme `cwebp`** : livré dans `backend/src/main/resources/cwebp`. Dependabot ne le suit pas : comparer sa version à chaque release.
- **Premier administrateur** : une fois par environnement, après l'inscription et la confirmation de son adresse,
  l'exploitant lui donne le rôle depuis la console PostgreSQL de l'add-on :

  ```sql
  UPDATE user_account SET role = 'ADMIN', role_changed_at = now()
  WHERE lower(email) = lower('adresse@exemple.fr') AND verified_at IS NOT NULL;
  ```

  La requête doit indiquer `UPDATE 1` ; `UPDATE 0` signifie que l'adresse est inconnue ou pas encore confirmée.
  Le rôle s'applique dès la requête suivante. Cette commande ne sert qu'à amorcer l'environnement : ensuite, les
  administrateurs donnent et retirent les rôles depuis la page « Administration » de l'application, chaque
  changement étant journalisé et annoncé par e-mail au titulaire. Choix et limites :
  [ADR 0010](documentation/adr/0010-account-roles.md).
- **Suppression d'un compte** : chaque inscrit supprime lui-même son compte depuis « Mon compte » ; le dernier
  administrateur doit d'abord en nommer un autre. Après la restauration d'une sauvegarde, les comptes supprimés
  depuis la date de la sauvegarde reviennent : les supprimer de nouveau d'après les lignes `Account … deleted` du
  journal. Choix et limites : [ADR 0011](documentation/adr/0011-account-deletion.md).
- **Restauration de la base** : au démarrage et chaque nuit, l'application efface ce qui semble abandonné (avis sans compte, photos sans
  avis). Une base à moitié restaurée lui ferait effacer des photos, qui n'ont pas de sauvegarde
  ([#135](https://github.com/Altex25/avis-stades/issues/135)). Dans l'ordre :
  1. Retirer la variable `PHOTO_BUCKET`, ce qui protège les photos, puis arrêter l'application (workflow « Recette power », action
     `stop`).
  2. Restaurer, puis comparer le nombre de lignes de `user_account`, `review`, `review_photo` et `stadium_photo` avec la sauvegarde.
  3. Démarrer sans la variable (action `start`) et lire le journal : aucune ligne « nothing is erased » ne doit apparaître. Les photos
     ne s'affichent pas encore, c'est normal.
  4. Remettre la variable et redémarrer.

  Les avis supprimés depuis la date de la sauvegarde reviennent eux aussi, sans leurs photos ([ADR 0014](documentation/adr/0014-submitting-a-review.md),
  [ADR 0016](documentation/adr/0016-handling-reports.md)).
- **« Nothing is erased » dans le journal** : la base ne connaît plus une part anormale des photos, ou aucun auteur d'avis n'a de compte.
  Rien n'a été effacé, mais la protection est partielle : retirer `PHOTO_BUCKET` tout de suite et redémarrer, puis vérifier la base. Si
  elle est saine, les photos en trop viennent d'une panne du stockage : remettre `PHOTO_BUCKET`, donner à `APP_PHOTOS_CLEANUP_FEW` le
  nombre de photos annoncé par le journal, redémarrer, puis retirer cette variable. Si elle ne connaît aucune photo, publier d'abord
  une photo de stade.
- **Bandeau et indexation** : la recette affiche un bandeau « Environnement de test » et demande aux moteurs
  de recherche de ne pas l'indexer (`X-Robots-Tag: noindex, nofollow`).
- **Identifiants** : secrets `CLEVER_TOKEN` et `CLEVER_SECRET`, variables `CLEVER_APP_ID` et `RECETTE_URL`,
  dans l'environnement GitHub « recette ».

## Licence

Tous droits réservés. Le code source est publié pour consultation uniquement ; aucune licence n'est accordée.
