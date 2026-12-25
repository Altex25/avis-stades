# Recette US06 · Consulter la fiche d'un stade

- Issue : #14
- Environnement : recette, https://recette.alexandrepy.fr/avis-stades/ (en local : http://localhost:8080/avis-stades/)
- Prérequis :
  - avis de démonstration chargés, ce que font les profils `recette` et `local` ;
  - aucun compte n'est nécessaire.
- Les nombres cités sont ceux des avis de démonstration. Dès que de vrais avis existent (US07), ils s'y ajoutent.

## Scénarios

| Scénario | Critère | Étapes | Résultat attendu |
| --- | --- | --- | --- |
| REC-06-01 | CA1 | Ouvrir la fiche du stade Bollaert-Delelis. | Sous le nom : « Lens, France · RC Lens · 38 223 places ». « Notes » donne « 3,7 sur 5 d'après 12 avis », puis cinq critères, chacun écrit « … sur 5 ». « Coût moyen du déplacement » donne cinq postes et un total de 86 €, « Par supporter, d'après 10 avis ; montants arrondis. » |
| REC-06-02 | CA2 | Sur la même fiche, regarder le premier encadré, sur ordinateur puis sur téléphone. | « Accessibilité PMR », « 3,8 sur 5 », « 9 avis sur 12 la renseignent. » L'encadré est visible sans faire défiler la page. |
| REC-06-03 | CA3 | Ouvrir la fiche de San Siro. | « Pas encore d'avis sur ce stade. Vous y êtes allé ? Donnez le premier. », avec un lien vers le formulaire. Aucun bloc de notes ni de coûts. |
| REC-06-04 | CA4 | Sur la fiche du stade Bollaert-Delelis, cliquer sur « Voir plus d'avis » jusqu'au dernier, puis chercher « masqué » dans la page. | 12 avis au total. L'avis masqué de démonstration n'apparaît pas, et ses montants (900 € par poste) ne pèsent pas dans le coût moyen. Depuis US09, REC-09-02 et REC-09-04 le vérifient aussi en masquant puis en rétablissant un avis. |
| REC-06-05 | CA5 | Lancer `node e2e/stadium-page-speed.mjs https://recette.alexandrepy.fr/avis-stades/stades/stade-bollaert-delelis` depuis `frontend/`. | La médiane est sous 2 000 ms et le poids sous 1 000 kB. Noter les deux valeurs dans les remarques. |
| REC-06-06 | CA6 | Sur la même fiche, lire les dates de publication des avis, avant et après « Voir plus d'avis ». | « Du plus récent au plus ancien » : les dates de publication décroissent, sans avis répété. |

## Contrôles transverses

- Au clavier seul, chaque « Détail des notes » s'ouvre avec Entrée ; après « Voir plus d'avis », le focus est sur le premier
  avis ajouté.
- Avec un lecteur d'écran, chaque note est lue en toutes lettres et les barres sont ignorées.
- Chaque avis fictif porte la mention « Avis de démonstration ».
- Sur téléphone et à 320 px de large, rien ne défile horizontalement.
- Les requêtes `/statistics` bloquées (outils de développement), les avis s'affichent et « Les notes et les coûts n'ont pas
  pu être chargés. » propose « Réessayer ». Et inversement avec `/reviews`.

## Exécution

| Scénario | Date | Version | Testeur | Résultat | Remarques |
| --- | --- | --- | --- | --- | --- |
| REC-06-01 | | | | | |
| REC-06-02 | | | | | |
| REC-06-03 | | | | | |
| REC-06-04 | | | | | |
| REC-06-05 | | | | | |
| REC-06-06 | | | | | |
