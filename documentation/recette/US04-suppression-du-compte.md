# Recette US04 · Supprimer son compte et ses données

- Issue : #10
- Environnement : recette, https://recette.alexandrepy.fr/avis-stades/ (en local : Mailpit sur http://localhost:8025)
- Prérequis :
  - deux comptes supporters confirmés, un compte administrateur seul de son rôle, avec des boîtes de test
    accessibles au testeur ;
  - deux navigateurs (ou une fenêtre privée) pour ouvrir deux sessions du même compte ;
  - accès au journal de l'application (console Clever Cloud) et à la console PostgreSQL de l'add-on pour REC-04-02.
- REC-04-03 est exécutable depuis US08 (#17), avec REC-08-06, et dans la file de modération depuis US09 (#18). REC-04-05 est exécutable depuis US07 (#15), avec REC-07-08.
- Depuis US10 (#19), REC-10-06 vérifie que les photos des avis disparaissent aussi du stockage.

| Scénario | Critère | Étapes | Résultat attendu |
| --- | --- | --- | --- |
| REC-04-01 | CA1 | Se connecter avec un supporter, cliquer sur son pseudo dans l'en-tête (« Mon compte »), puis « Supprimer mon compte… ». Valider sans mot de passe, puis avec un mot de passe faux, puis six fois de suite avec un mot de passe faux. Se connecter ensuite avec l'administrateur seul et tenter de supprimer son compte avec le bon mot de passe. | « Mon compte » montre le pseudo, l'adresse, la date d'inscription et le rôle. Sans mot de passe : « Saisissez votre mot de passe. » sous le champ, qui reçoit le focus, sans envoi. Mot de passe faux : « Mot de passe incorrect. », qui reçoit le focus ; le compte existe toujours. Au sixième essai : « Trop d'essais. Réessayez dans … ». L'administrateur seul : « Vous êtes le dernier administrateur. Nommez d'abord un autre administrateur dans l'Administration. » ; le compte existe toujours. |
| REC-04-02 | CA2 | Avec le second supporter, noter son identifiant (`SELECT id FROM user_account WHERE pseudo = '…';`), demander un lien de confirmation (« Recevoir un nouveau lien ») sans l'ouvrir, puis supprimer le compte avec le bon mot de passe. Interroger `user_account`, `email_verification_token`, `one_time_code` et `role_change` pour cet identifiant, et lire le journal. | Le compte, ses liens de confirmation et ses codes ont disparu ; les lignes de `role_change` qui le concernaient sont gardées avec la référence vide (« compte supprimé » dans l'Administration). Le journal contient « Account … deleted from … », sans adresse ni pseudo. Avis, brouillons et photos : vérifiés avec US07, US10 et US11. |
| REC-04-03 | CA3 | Déposer un signalement avec un compte, supprimer ce compte, puis ouvrir la file de modération. | Le signalement est toujours là, sans pseudo ni lien vers le compte. |
| REC-04-04 | CA4 | Ouvrir deux sessions du premier supporter (deux navigateurs). Dans la première, supprimer le compte. Dans la seconde, cliquer sur « Mon compte ». Ouvrir la boîte de test, puis s'inscrire de nouveau avec la même adresse et le même pseudo, puis avec un autre pseudo. | Retour sur l'accueil avec « Votre compte a été supprimé. Un e-mail de confirmation vous a été envoyé. », qui reçoit le focus ; l'en-tête propose « Se connecter ». La seconde session est déconnectée à sa requête suivante (« Connectez-vous pour voir votre compte. »). L'e-mail « votre compte a été supprimé » donne la date et l'heure, annonce la réinscription possible et le pseudo indisponible 7 jours, et invite à prévenir le bureau en cas de surprise. Le même pseudo est refusé comme déjà pris ; l'autre pseudo est accepté et un e-mail de confirmation part. |
| REC-04-05 | CA5 | Noter la moyenne d'un stade noté par un compte, supprimer ce compte, puis rouvrir la page du stade. | La moyenne et le nombre d'avis sont recalculés sans les avis du compte. |

## Contrôles transverses

- Au clavier seul, tout le parcours est réalisable : lien « Mon compte » de l'en-tête, « Supprimer mon compte… »,
  champ du mot de passe, « Supprimer définitivement », « Annuler », « ← Mon compte ».
- Avec un lecteur d'écran, le lien de l'en-tête est lu « pseudo, mon compte » ; l'aide du champ, les erreurs, la
  suppression en cours et la confirmation sur l'accueil sont lues dès qu'elles apparaissent.
- Sur téléphone, les sections de « Mon compte » et l'écran de suppression s'affichent sans défilement horizontal.

## Exécution

| Scénario | Date | Version | Testeur | Résultat | Remarques |
| --- | --- | --- | --- | --- | --- |
| REC-04-01 | | | | | |
| REC-04-02 | | | | | |
| REC-04-03 | | | | | Voir REC-08-06 |
| REC-04-04 | | | | | |
| REC-04-05 | | | | | Voir REC-07-08 |
