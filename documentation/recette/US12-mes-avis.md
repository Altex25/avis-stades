# Recette US12 · Retrouver et supprimer ses avis

- Issue : #20
- Environnement : recette, https://recette.alexandrepy.fr/avis-stades/ (en local : http://localhost:8080/avis-stades/)
- Prérequis :
  - deux comptes supporters et un compte modérateur ;
  - le premier compte a publié trois avis sur trois stades, dont un avec une photo et une ville de départ ;
  - pour REC-12-04, un compte de plus de 20 avis (10 par heure au plus), ou une exécution en local.

## Scénarios

| Scénario | Critère | Étapes | Résultat attendu |
| --- | --- | --- | --- |
| REC-12-01 | CA1 | Avec le premier compte, ouvrir « Mon compte », puis « Voir mes avis ». Déplier « Voir mon avis ». | Les trois avis, du plus récemment publié au plus ancien, avec le stade, la date de visite, « Publié », la note et le coût total. Commentaire, photo, notes et ville de départ, « visible de vous seul », se déplient. |
| REC-12-02 | CA2 | Signaler un des avis avec le second compte, le masquer avec le modérateur en expliquant pourquoi. Recharger « Mes avis » avant et après la décision. | Rien n'indique le signalement. Après la décision : « Masqué », la date, le motif et l'explication, sans le nom du modérateur. |
| REC-12-03 | CA3 | Avec le second compte, ouvrir « Mes avis ». Ouvrir la même page sans compte. | Seuls les avis du second compte s'affichent. Sans compte : « Connectez-vous pour voir vos avis. » |
| REC-12-04 | CA4 | Avec plus de 20 avis, supprimer le premier, puis choisir « Voir plus d'avis ». | 20 avis, puis la suite, sans manque ni répétition. |
| REC-12-05 | CA5 | Supprimer l'avis avec photo : choisir « Garder l'avis », puis recommencer et confirmer. Ouvrir la fiche du stade, puis donner un avis sur la même visite. | La confirmation prévient que c'est définitif. L'avis disparaît de la page et de la fiche, les moyennes sont refaites, ses fichiers ne sont plus dans le bucket, et le nouvel avis est publié. |
| REC-12-06 | CA6 | Avec le second compte, envoyer `DELETE /api/account/reviews/{id}` sur un avis du premier (outils du navigateur), puis sur un identifiant au hasard. | La même réponse 404 dans les deux cas. L'avis est toujours là. |

## Contrôles transverses

- Au clavier seul et avec un lecteur d'écran : après une suppression, le message est annoncé et le focus va sur l'avis suivant.
- Sur un écran de 320 px, pas de défilement horizontal.
- Le journal contient l'identifiant de l'avis supprimé et du compte, jamais le commentaire ni la ville.

## Exécution

| Scénario | Date | Version | Testeur | Résultat | Remarques |
| --- | --- | --- | --- | --- | --- |
| REC-12-01 | | | | | |
| REC-12-02 | | | | | |
| REC-12-03 | | | | | |
| REC-12-04 | | | | | |
| REC-12-05 | | | | | |
| REC-12-06 | | | | | |
