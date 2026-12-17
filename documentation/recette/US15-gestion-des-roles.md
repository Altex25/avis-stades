# Recette US15 · Gérer les rôles des comptes

- Issue : #85
- Environnement : recette, https://recette.alexandrepy.fr/avis-stades/ (en local : Mailpit sur http://localhost:8025)
- Prérequis :
  - un compte administrateur confirmé (requête SQL du README pour le premier), un compte modérateur et deux comptes
    supporters confirmés, avec des boîtes de test accessibles au testeur ; un troisième compte inscrit mais non
    confirmé ;
  - deux navigateurs (ou une fenêtre privée) pour garder ouvertes en même temps la session de l'administrateur et
    celle du compte dont le rôle change ;
  - accès au journal de l'application (console Clever Cloud) et à la console PostgreSQL de l'add-on pour REC-15-04.

| Scénario | Critère | Étapes | Résultat attendu |
| --- | --- | --- | --- |
| REC-15-01 | CA1 | Se connecter avec l'administrateur, ouvrir « Administration » et valider le code. Chercher le pseudo d'un supporter par son début, en majuscules. Chercher ensuite son adresse e-mail complète, puis seulement `@` suivi du domaine. Chercher le compte non confirmé. | La page montre « Équipe » (administrateurs puis modérateurs, avec « depuis le » quand le rôle a été donné dans l'application), « Ajouter à l'équipe » et « Derniers changements ». La recherche par pseudo annonce « N comptes trouvés » et chaque résultat donne l'adresse masquée (`j•••@…`), le rôle actuel et la date d'inscription. L'adresse complète trouve le compte ; le domaine seul et le compte non confirmé donnent « Aucun compte ne correspond à « … ». ». Aucune adresse n'apparaît en clair. |
| REC-15-02 | CA2 | Dans le second navigateur, se connecter avec le supporter. Dans le premier, ouvrir sa fiche (« Voir la fiche »), choisir « Modérateur » au clavier (flèches) et « Enregistrer le rôle ». Dans le second navigateur, sans se reconnecter, cliquer sur « Modération », puis recharger la page. Ramener ensuite le compte au rôle « Membre » et réessayer « Modération » dans le second navigateur. | Retour sur la page d'arrivée avec « … a maintenant le rôle modérateur. … », qui reçoit le focus. Dans le second navigateur, la requête suivante demande le code à usage unique (écran « Confirmez votre connexion »), puis ouvre l'espace modération après validation ; après rechargement, le lien « Modération » apparaît dans l'en-tête. Une fois le compte ramené au rôle membre, sa requête suivante affiche « Cet espace est réservé à l'équipe de modération. » et le lien disparaît. |
| REC-15-03 | CA3 | L'administrateur étant le seul, ouvrir sa propre fiche depuis « Équipe » (« Modifier »), choisir « Membre » et enregistrer. Nommer ensuite un autre compte administrateur et recommencer. | Premier essai refusé : « … est le dernier administrateur. Nommez d'abord un autre administrateur avant de lui retirer ce rôle. », qui reçoit le focus ; le rôle n'a pas changé et le journal contient « Last administrator kept for account … ». Une fois un second administrateur nommé, le changement est accepté et l'espace Administration affiche « Cet espace est réservé aux administrateurs. » à l'ancien administrateur. |
| REC-15-04 | CA4 | Après REC-15-02, ouvrir la boîte de test du supporter et regarder « Derniers changements ». Dans la console PostgreSQL : `SELECT author_id, account_id, old_role, new_role, changed_at FROM role_change ORDER BY changed_at DESC LIMIT 3;`. Lire le journal de l'application. | Un e-mail « votre rôle a changé » par changement : il donne la date, le nouveau rôle et ses droits, annonce le code à usage unique pour un rôle d'équipe, invite à prévenir le bureau en cas de surprise et ne nomme pas l'administrateur. « Derniers changements » liste le changement avec l'auteur, le compte et les deux rôles ; la table contient la même chose avec la date. Le journal contient « Role of account … changed from MEMBER to MODERATOR by … from … », sans adresse e-mail. |
| REC-15-05 | CA5 | Dans les outils de développement, appeler `GET /avis-stades/api/admin/team` puis `PUT /avis-stades/api/admin/accounts/{id}/role` : avec le supporter, avec le modérateur confirmé, puis avec un administrateur connecté sans avoir validé de code. | Supporter et modérateur : 403, sans proposition de code. Administrateur sans code : 401 au format JSON avec `"code":"second-factor-required"`. Aucun rôle ne change. |

## Contrôles transverses

- Au clavier seul, tout le parcours est réalisable : recherche, « Voir la fiche », choix du rôle avec les flèches,
  « Enregistrer le rôle », « Annuler », « Modifier ».
- Avec un lecteur d'écran, le nombre de résultats, la confirmation et le refus sont lus dès qu'ils apparaissent ;
  chaque bouton « Modifier » et « Voir la fiche » annonce le pseudo concerné.
- Sur téléphone, les deux colonnes de la page d'arrivée passent l'une sous l'autre sans défilement horizontal.

## Exécution

| Scénario | Date | Version | Testeur | Résultat | Remarques |
| --- | --- | --- | --- | --- | --- |
| REC-15-01 | | | | | |
| REC-15-02 | | | | | |
| REC-15-03 | | | | | |
| REC-15-04 | | | | | |
| REC-15-05 | | | | | |
