# Recette US05 · Rechercher un stade

- Issue : #13
- Environnement : recette, https://recette.alexandrepy.fr/avis-stades/ (en local : http://localhost:8080/avis-stades/)
- Prérequis :
  - extension `unaccent` acceptée par la base : `CREATE EXTENSION IF NOT EXISTS unaccent;` dans la console PostgreSQL
    de l'add-on, avant le déploiement ;
  - aucun compte n'est nécessaire.
- Le catalogue s'enrichit avec le temps : les nombres de stades cités sont ceux du premier import.

## Scénarios

| Scénario | Critère | Étapes | Résultat attendu |
| --- | --- | --- | --- |
| REC-05-01 | CA1 | Ouvrir l'accueil. Saisir « l », puis « lens ». Saisir ensuite « VELODROME », « villeneuve d'ascq », « munchen », « psg », « inter », « madrid » et « italie ». Ouvrir un résultat, puis revenir en arrière. | À l'arrivée, tout le catalogue est listé (« 99 stades référencés. »). « l » ne change rien ; « lens » donne le stade Bollaert-Delelis, « Lens, France · RC Lens ». Les autres recherches donnent le stade Vélodrome, le stade Pierre-Mauroy, l'Allianz Arena, le Parc des Princes, San Siro (« AC Milan, Inter Milan »), trois stades à Madrid et les stades italiens. La fiche montre la ville, le pays, le club, la capacité et « Pas encore d'avis sur ce stade. ». Au retour, la recherche et ses résultats sont toujours là. |
| REC-05-02 | CA2 | Saisir « bolaert ». | « Aucun stade ne correspond à « bolaert ». Vérifiez l'orthographe. Le stade n'est peut-être pas encore référencé. » |
| REC-05-03 | CA3 | Sans souris, aller jusqu'au champ avec Tab, saisir « madrid », passer d'un résultat à l'autre avec Tab et ouvrir le dernier avec Entrée. Recommencer avec un lecteur d'écran. | Le focus est toujours visible et reste dans le champ pendant la recherche. Chaque résultat est atteint, dans l'ordre affiché. Le lecteur d'écran annonce « 3 stades trouvés pour « madrid ». » sans que le focus bouge, puis le nom du stade à l'ouverture de la fiche. |
| REC-05-04 | CA4 | Saisir `%%`, `'; DROP TABLE stadium; --` et `<script>alert(1)</script>`. Effacer ensuite la recherche. | Chaque saisie est affichée telle quelle dans « Aucun stade ne correspond à… », sans erreur ni fenêtre d'alerte. Le catalogue complet revient ensuite, avec le même nombre de stades. |
| REC-05-05 | CA5 | En local, lancer `infra/load/stadium-search.js` comme l'indique le README. En recette, seulement si les conditions de Clever Cloud le permettent. | 95 % des réponses arrivent en moins de 800 ms avec 200 utilisateurs simultanés, et moins de 1 % échouent. Une mesure locale ne vaut pas pour la recette : l'indiquer dans les remarques. |

## Contrôles transverses

- Sur téléphone, le champ, la liste et la fiche s'affichent sans défilement horizontal.
- L'adresse `/stades/inconnu` affiche « Stade introuvable » et un lien vers tous les stades.
- Réseau coupé (outils de développement), une recherche affiche « Les stades n'ont pas pu être chargés. Réessayez dans
  quelques instants. » et un bouton « Réessayer », qui relance la même recherche une fois le réseau revenu.
- Un lien partagé avec une recherche (`/?q=madrid`) ouvre l'accueil avec cette recherche.

## Exécution

| Scénario | Date | Version | Testeur | Résultat | Remarques |
| --- | --- | --- | --- | --- | --- |
| REC-05-01 | | | | | |
| REC-05-02 | | | | | |
| REC-05-03 | | | | | |
| REC-05-04 | | | | | |
| REC-05-05 | | | | | |
