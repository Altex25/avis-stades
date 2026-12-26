# Recette US20 · Supprimer un avis en tant qu'administrateur

- Issue : #124
- Environnement : recette, https://recette.alexandrepy.fr/avis-stades/ (en local : http://localhost:8080/avis-stades/)
- Prérequis :
  - deux comptes supporters, un compte modérateur et un compte administrateur, avec des adresses e-mail lisibles ;
  - trois avis du premier supporter, dont un avec photo et un signalé par le second ; un avis de l'administrateur.

## Scénarios

| Scénario | Critère | Étapes | Résultat attendu |
| --- | --- | --- | --- |
| REC-20-01 | CA1 | Lire la fiche d'un stade sans compte, puis avec chaque compte. Ouvrir un avis signalé avec le modérateur, puis avec l'administrateur. | « Supprimer » sous les avis des autres et « Supprimer définitivement… » dans la modération, pour l'administrateur seulement. |
| REC-20-02 | CA2 | Avec l'administrateur, dans une nouvelle session, choisir « Supprimer » sur l'avis avec photo. Confirmer le code, choisir un motif, écrire une explication, puis « Garder l'avis ». Recommencer et confirmer. | Le code est demandé, puis la page s'ouvre sur cet avis. Rien ne change après « Garder l'avis ». Ensuite : « L'avis est supprimé. Son auteur est prévenu. » L'avis, sa part dans les moyennes et ses fichiers du bucket ont disparu. |
| REC-20-03 | CA3 | Envoyer sans motif ni explication, puis avec une explication de plus de 1 000 caractères. | Chaque erreur est listée et mène à son champ. Rien n'est supprimé. |
| REC-20-04 | CA4 | Supprimer un avis signalé par un autre membre. Lire les deux boîtes. | L'auteur reçoit le motif, l'explication et ses recours, avec « à la suite d'un signalement ». La personne qui a signalé apprend que l'avis est supprimé, sans l'explication. |
| REC-20-05 | CA5 | Avec le modérateur, ouvrir « Traités ». | « Supprimé · propos injurieux », la date, le stade et l'administrateur, puis « Motivation effacée avec l'avis ». |
| REC-20-06 | CA6 | Avec le modérateur, ouvrir l'adresse de la page de suppression, puis envoyer `POST /api/admin/reviews/{id}/deletion` et une décision `DELETED` (outils du navigateur). | « Cet espace est réservé aux administrateurs. » Réponses 403 et 400. L'avis est toujours là. |
| REC-20-07 | CA7 | Avec l'administrateur, lire son propre avis sur la fiche, puis ouvrir l'adresse de sa page de suppression. | Pas de bouton sur la fiche. La page renvoie vers « Mes avis ». |

## Contrôles transverses

- Au clavier seul et avec un lecteur d'écran : erreurs, confirmation et message final annoncés.
- Quitter la page avec une saisie demande une confirmation.
- Le journal contient l'identifiant de l'avis et de la décision, jamais l'explication.

## Exécution

| Scénario | Date | Version | Testeur | Résultat | Remarques |
| --- | --- | --- | --- | --- | --- |
| REC-20-01 | | | | | |
| REC-20-02 | | | | | |
| REC-20-03 | | | | | |
| REC-20-04 | | | | | |
| REC-20-05 | | | | | |
| REC-20-06 | | | | | |
| REC-20-07 | | | | | |
