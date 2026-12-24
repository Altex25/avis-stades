# Recette US03 · Double authentification des modérateurs et des admins

- Issue : #9
- Environnement : recette, https://recette.alexandrepy.fr/avis-stades/ (en local : Mailpit sur http://localhost:8025)
- Prérequis :
  - la variable `ONE_TIME_CODE_KEY` est définie dans Clever Cloud (README, section « Recette ») ;
  - trois comptes confirmés, avec des boîtes de test accessibles au testeur : un supporter, un modérateur et un
    administrateur ; les rôles sont donnés par la requête SQL du README (`role = 'MODERATOR'` ou `'ADMIN'`) ;
  - accès au journal de l'application (console Clever Cloud) pour REC-03-03 et REC-03-05.

| Scénario | Critère | Étapes | Résultat attendu |
| --- | --- | --- | --- |
| REC-03-01 | CA1 | Se connecter avec le compte modérateur. Cliquer sur « Modération » dans l'en-tête. Cliquer sur « M'envoyer un code ». Ouvrir la boîte de test. | La page « Confirmez votre connexion » explique que l'espace modération demande un code ; aucun e-mail n'est envoyé avant le clic. Après le clic, la page indique l'adresse masquée (`s•••@…`) et la durée de 5 minutes, le champ « Code reçu par e-mail » reçoit le focus, et « Renvoyer le code » n'est proposé qu'après 1 minute. L'e-mail « votre code de confirmation » contient un code à 6 chiffres, valable 5 minutes. |
| REC-03-02 | CA2 | Saisir le code reçu (le coller avec des espaces, par exemple `482 913`) et valider. Recharger la page. Avec le compte administrateur, refaire le parcours depuis « Administration ». | La page « Espace modération » s'affiche et son titre reçoit le focus ; elle reste accessible après rechargement sans nouveau code. L'administrateur accède de même à « Administration », puis à « Modération » sans nouveau code. |
| REC-03-03 | CA3 | Se reconnecter avec le compte modérateur, ouvrir « Modération », demander un code et saisir un code faux. Attendre 5 minutes sans quitter la page, puis valider le bon code. Demander un nouveau code et le valider. Se déconnecter, se reconnecter, ouvrir « Modération », demander un code et saisir le code précédent, déjà utilisé. | Code faux : « Code incorrect. Il vous reste 4 essais. », qui reçoit le focus. Au bout de 5 minutes, la page annonce d'elle-même « Ce code a expiré ou n'est plus valable. Demandez un nouveau code. » avec un bouton de nouveau code, et le code expiré est refusé avec le même message. Le nouveau code ouvre l'espace. Le code déjà utilisé est refusé (« Code incorrect »). Le journal contient « Second-factor code refused » avec les motifs `wrong` et `expired` et l'adresse de la requête, sans le code ni l'adresse e-mail. |
| REC-03-04 | CA4 | Se connecter avec le compte supporter. Ouvrir `/avis-stades/moderation` et `/avis-stades/administration` par la barre d'adresse. | Aucun lien « Modération » ni « Administration » dans l'en-tête ; les deux pages affichent « Cet espace est réservé … » sans écran de code, et aucun e-mail n'est reçu. Un appel direct à `POST /api/session/code` (outils de développement) répond 403 `second-factor-not-allowed`. |
| REC-03-05 | CA5 | Se connecter avec le compte modérateur sans valider de code, puis ouvrir directement `/avis-stades/api/moderation/workspace` dans un nouvel onglet. | Réponse 401 au format JSON avec `"code":"second-factor-required"`, sans redirection. Le journal contient « Second factor required for account … » avec l'adresse de la requête. |

## Contrôles transverses

- Au clavier seul, tout le parcours est réalisable : liens de l'en-tête, « M'envoyer un code », champ, « Valider »,
  « Renvoyer le code » et « Demander un nouveau code ».
- Sur téléphone, le clavier numérique s'ouvre dans le champ du code et le code reçu est proposé par le système
  (`inputmode="numeric"`, `autocomplete="one-time-code"`).
- Avec un lecteur d'écran, chaque erreur est lue dès qu'elle apparaît ; le compte à rebours du renvoi n'est pas
  annoncé à chaque seconde.

## Exécution

| Scénario | Date | Version | Testeur | Résultat | Remarques |
| --- | --- | --- | --- | --- | --- |
| REC-03-01 | | | | | |
| REC-03-02 | | | | | |
| REC-03-03 | | | | | |
| REC-03-04 | | | | | |
| REC-03-05 | | | | | |
