# Recette US19 · Photo d'un stade

- Issue : #120
- Environnement : recette, https://recette.alexandrepy.fr/avis-stades/ (en local : http://localhost:8080/avis-stades/)
- Prérequis :
  - stockage Cellar créé et lié (README, « Recette ») ;
  - un compte administrateur, un compte modérateur et un compte supporter ;
  - une photo horizontale de stade prise avec la localisation activée, une photo verticale, et une photo sous licence Creative Commons
    avec l'adresse de sa page.

## Scénarios

| Scénario | Critère | Étapes | Résultat attendu |
| --- | --- | --- | --- |
| REC-19-01 | CA1 | Avec l'administrateur, ouvrir « Administration », puis « Stades ». Chercher « lens », puis cocher « Sans photo seulement ». | Le nombre de stades avec photo s'affiche. La liste suit la recherche et la case ; le retour depuis un stade les retrouve. |
| REC-19-02 | CA2 | Ouvrir un stade, choisir la photo horizontale, changer la partie à garder. | Deux aperçus, téléphone et ordinateur, qui suivent le cadrage. Rien n'est encore visible sur la fiche. |
| REC-19-03 | CA3 | Enregistrer sans auteur ni licence, puis avec « CC BY-SA 4.0 » sans lien. Choisir ensuite la photo verticale. | Chaque erreur est listée et mène à son champ. La photo verticale est refusée, l'aperçu précédent reste. |
| REC-19-04 | CA4 | Compléter le crédit et enregistrer. Ouvrir la fiche en navigation privée, sur ordinateur puis sur téléphone. Lire les métadonnées de l'image. Ouvrir un stade sans photo. | Bandeau pleine largeur, crédit avec ses deux liens, aucune position GPS. Le stade sans photo garde son en-tête. |
| REC-19-05 | CA5 | Relever le nombre de fichiers du bucket. Corriger l'auteur, remplacer la photo, puis la retirer. | Confirmation à chaque fois, avec le nom et la date du dernier changement. Deux fichiers de moins à la fin. |
| REC-19-06 | CA6 | Ouvrir une fiche avec chaque compte, puis sans compte. Avec l'administrateur, suivre « Modifier la page du stade » dans une nouvelle session. | Bouton visible du seul administrateur. Le code est demandé, puis la page de ce stade s'ouvre. |
| REC-19-07 | CA7 | Avec le modérateur, puis le supporter, ouvrir l'adresse `/administration/stades`. | « Cet espace est réservé aux administrateurs. » |
| REC-19-08 | CA8 | `cd frontend && node e2e/stadium-page-speed.mjs <adresse de la fiche avec photo>` | Moins de 2 000 ms et de 1 Mo. « Notes » est au-dessus d'« Accessibilité PMR ». |

## Contrôles transverses

- Tout le parcours au clavier seul, puis avec VoiceOver : erreurs, préparation de la photo et confirmations annoncées.
- Quitter la page avec un changement en cours : une question est posée.
- Stockage délié : « La photo n'a pas pu être enregistrée… » et la saisie reste ; la fiche montre son fond sombre.
- À 320 px de large et à 400 % de zoom, rien ne défile horizontalement.
- Le journal ne contient ni l'auteur de la photo, ni sa source, ni une adresse signée.

## Exécution

| Scénario | Date | Version | Testeur | Résultat | Remarques |
| --- | --- | --- | --- | --- | --- |
| REC-19-01 | | | | | |
| REC-19-02 | | | | | |
| REC-19-03 | | | | | |
| REC-19-04 | | | | | |
| REC-19-05 | | | | | |
| REC-19-06 | | | | | |
| REC-19-07 | | | | | |
| REC-19-08 | | | | | |
