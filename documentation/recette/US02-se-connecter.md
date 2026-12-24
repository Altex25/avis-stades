# Recette US02 · Se connecter et se déconnecter

- Issue : #8
- Environnement : recette, https://recette.alexandrepy.fr/avis-stades/
- Prérequis : un compte confirmé (adresse de test et mot de passe connus du testeur) ; pour REC-02-05, un second
  compte inscrit mais non confirmé. Navigateur avec les outils de développement (onglet Application ou Stockage).

| Scénario | Critère | Étapes | Résultat attendu |
| --- | --- | --- | --- |
| REC-02-01 | CA1 | Ouvrir « Se connecter » depuis l'en-tête. Saisir l'adresse du compte confirmé (en changeant la casse) et son mot de passe, valider. Recharger la page. | Retour à l'accueil ; l'en-tête affiche le pseudo et un bouton « Se déconnecter », y compris après rechargement. Dans les outils de développement, le cookie `JSESSIONID` est marqué HttpOnly, Secure et SameSite=Lax. |
| REC-02-02 | CA2 | Se connecter avec la bonne adresse et un mauvais mot de passe, puis avec une adresse sans compte et un mot de passe quelconque. | Les deux fois, le même message « Adresse e-mail ou mot de passe incorrect. » s'affiche et reçoit le focus ; rien n'indique quel champ est faux. |
| REC-02-03 | CA3 | Avec la même adresse, échouer cinq fois de suite, puis tenter une sixième fois, même avec le bon mot de passe. Attendre 30 secondes et réessayer avec le bon mot de passe. | La sixième tentative affiche « Trop de tentatives. Réessayez dans 30 secondes. » ; après l'attente, la connexion réussit. Le journal de l'application contient les échecs et le ralentissement, sans l'adresse ni le mot de passe. |
| REC-02-04 | CA4 | Connecté, cliquer sur « Se déconnecter ». Revenir en arrière dans le navigateur puis recharger la page. | Retour à l'accueil avec le message « Vous êtes déconnecté. », qui reçoit le focus ; l'en-tête propose « Se connecter » ; le cookie `JSESSIONID` a disparu et la session n'est plus reconnue après le retour arrière. |
| REC-02-05 | CA5 | Se connecter avec le compte non confirmé et son bon mot de passe, puis avec un mauvais mot de passe. | Avec le bon mot de passe : « Confirmez d'abord votre adresse e-mail : ouvrez le lien reçu lors de l'inscription. », avec le lien « Recevoir un nouveau lien » ; aucune session n'est ouverte. Avec un mauvais mot de passe : le message générique de REC-02-02. |

## Contrôles transverses

- Au clavier seul, tout le parcours est réalisable : lien d'évitement, champs, bouton « Afficher », bouton « Se
  connecter », liens et bouton « Se déconnecter ».
- La saisie automatique du navigateur propose l'adresse et le mot de passe enregistrés (`username`,
  `current-password`).

## Exécution

| Scénario | Date | Version | Testeur | Résultat | Remarques |
| --- | --- | --- | --- | --- | --- |
| REC-02-01 | | | | | |
| REC-02-02 | | | | | |
| REC-02-03 | | | | | |
| REC-02-04 | | | | | |
| REC-02-05 | | | | | |
