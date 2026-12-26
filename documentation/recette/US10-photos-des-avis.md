# Recette US10 · Ajouter jusqu'à 3 photos à son avis

- Issue : #19
- Environnement : recette, https://recette.alexandrepy.fr/avis-stades/ (en local : http://localhost:8080/avis-stades/)
- Prérequis :
  - stockage Cellar créé et lié (README, « Recette ») ;
  - deux comptes supporters, Marc et Julien, et une modératrice, Sophie ;
  - sur un téléphone, trois vraies photos prises avec la localisation activée, dont une à la verticale ; un PDF renommé en `.jpg`.

## Scénarios

| Scénario | Critère | Étapes | Résultat attendu |
| --- | --- | --- | --- |
| REC-10-01 | CA1 | Avec Marc, sur le téléphone, donner un avis. À l'étape 4, ajouter les trois photos, puis essayer une quatrième. | Trois aperçus, à l'endroit. « Vous avez ajouté 3 photos, le maximum. » Le bouton d'ajout a disparu. |
| REC-10-02 | CA2 | Publier, ouvrir une photo depuis la fiche, l'enregistrer sur un ordinateur, puis lire ses métadonnées (`exiftool` ou les informations du fichier). | Fichier WebP, sans position GPS ni modèle de téléphone. La photo verticale est droite. Noter le délai de publication. |
| REC-10-03 | CA3 | Ajouter le PDF renommé en `.jpg`. | « … : ce fichier n'est pas une image lisible. » Aucune photo ajoutée. |
| REC-10-04 | CA4 | Ajouter une photo sans description et « Continuer », puis cocher « Photo décorative ». | « Décrivez la photo, ou indiquez qu'elle est décorative. », puis passage à la relecture. |
| REC-10-05 | CA5 | Sur la fiche, copier l'adresse d'une vignette. L'ouvrir en navigation privée, sans la partie après `?`, puis en entier plus d'une heure après. | Refus dans les deux cas. Sur la fiche, les photos s'affichent toujours. |
| REC-10-06 | CA6 | Relever le nombre de fichiers du bucket, supprimer le compte de Marc, puis compter de nouveau. | Six fichiers de moins (deux par photo). |
| REC-10-07 | Accessibilité | Ajouter, décrire, retirer et agrandir une photo au clavier seul, puis avec VoiceOver. | Ajout, retrait, refus et erreurs annoncés ; la fenêtre se ferme avec Échap et rend le focus à la vignette. |

## Contrôles transverses

- Julien signale l'avis de Marc : Sophie voit les photos et leurs descriptions. Elle le masque : les photos disparaissent de la fiche,
  et l'adresse `…/reviews/<avis>/photos/<photo>` répond 404. Sophie les voit encore.
- Stockage délié : un avis sans photo se publie ; avec photos, « Vos photos n'ont pas pu être envoyées… » et la saisie reste. Sur la
  fiche, les descriptions remplacent les photos.
- « Continuer » pendant la préparation des photos : la page demande de patienter.
- Une vingtaine d'envois de photos au même moment : le site répond toujours, et les envois en trop peuvent être réessayés.
- Réseau coupé pendant l'envoi, puis « Réessayer » : un seul avis, trois photos.
- Vitesse de la fiche avec photos : moins de 2 s et de 1 Mo (`node e2e/stadium-page-speed.mjs`).
- Le journal ne contient ni description ni adresse signée.
- À 320 px de large, rien ne défile horizontalement.

## Exécution

| Scénario | Date | Version | Testeur | Résultat | Remarques |
| --- | --- | --- | --- | --- | --- |
| REC-10-01 | | | | | |
| REC-10-02 | | | | | |
| REC-10-03 | | | | | |
| REC-10-04 | | | | | |
| REC-10-05 | | | | | |
| REC-10-06 | | | | | |
| REC-10-07 | | | | | |
