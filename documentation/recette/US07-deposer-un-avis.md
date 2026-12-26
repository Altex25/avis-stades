# Recette US07 · Déposer un avis

- Issue : #15
- Environnement : recette, https://recette.alexandrepy.fr/avis-stades/ (en local : http://localhost:8080/avis-stades/, Mailpit
  sur http://localhost:8025)
- Prérequis :
  - un compte supporter confirmé, créé pour la recette : il est supprimé à la fin ;
  - accès à la console PostgreSQL pour REC-07-02 et au journal de l'application pour REC-07-06.
- Jouer les scénarios dans l'ordre, REC-04-05 en dernier : il supprime le compte et ses avis.
- Dix avis au plus par compte et par heure.

## Scénarios

| Scénario | Critère | Étapes | Résultat attendu |
| --- | --- | --- | --- |
| REC-07-01 | CA1 | Sans être connecté, ouvrir la fiche de San Siro, cliquer sur « Donner mon avis » et se connecter. Donner une date passée, un billet à 30, une note à chaque critère et « Je ne sais pas » pour l'accessibilité PMR. Continuer jusqu'à la relecture, puis « Publier mon avis ». | Après la connexion, le formulaire s'ouvre. Après l'envoi, la fiche affiche « Votre avis est publié. » et l'avis en tête de liste. |
| REC-07-02 | CA2 | Donner un avis sur un autre stade en indiquant un transport, une ville de départ et un commentaire. Puis : `SELECT transport_mode, departure_city FROM review ORDER BY published_at DESC LIMIT 1;` | L'avis affiche le transport et le commentaire, pas la ville. La base contient les deux valeurs. |
| REC-07-03 | CA3 | Dans le formulaire, « Continuer » sans date, puis avec une date de demain. À l'étape Coûts : aucun poste, puis « -5 », puis « douze ». À l'étape Notes : oublier un critère. | À chaque fois, l'étape ne change pas, un résumé des erreurs reçoit le focus, chaque lien mène au champ et le message est écrit à côté du champ (au-dessus des postes si aucun n'est rempli). |
| REC-07-04 | CA4 | Donner un second avis sur San Siro avec la même date que REC-07-01. | Retour à l'étape Visite : « Vous avez déjà donné votre avis sur ce stade pour cette date. » Avec une autre date, l'avis est publié. |
| REC-07-05 | CA5 | À la relecture, couper le réseau (outils de développement) et publier. Rétablir le réseau, « Réessayer ». | « Votre avis n'a pas pu être envoyé. Votre saisie est conservée : réessayez dans quelques instants. » Puis l'avis est publié, une seule fois. |
| REC-07-06 | CA6 | Noter le nombre d'avis d'un stade, donner un avis, attendre trois secondes sur la fiche. Lire le journal. | « d'après N avis » augmente de 1 sans recharger la page. Le journal donne les identifiants de l'avis, du stade et du compte, ni commentaire ni ville. |
| REC-07-07 | CA7 | Donner un avis avec le commentaire `<script>alert(1)</script>`. | Le texte s'affiche tel quel à la relecture et sur la fiche ; aucune fenêtre ne s'ouvre. |
| REC-07-08 | CA8 | Exécuter REC-04-05 de l'US04 : noter le nombre d'avis d'un stade, supprimer le compte, rouvrir la fiche. | Les avis du compte ont disparu ; la moyenne et le nombre d'avis sont recalculés. |
| REC-07-09 | Accessibilité | Donner un avis au clavier seul, puis avec VoiceOver. | Chaque étape, champ, groupe de notes et erreur est annoncé ; l'envoi est possible. |

## Contrôles transverses

- Le bouton Retour du téléphone ramène à l'étape précédente, sans rien effacer.
- « Quitter » avec une saisie demande une confirmation ; Échap ou « Continuer mon avis » garde la saisie.
- « Modifier » depuis la relecture y ramène après « Continuer ».
- Après la publication, le bouton Retour ne rouvre pas le formulaire.
- Connecté sous un autre pseudo dans un second onglet avant de publier : un message le dit, et rien n'est publié avant
  « Réessayer ».
- `connexion?retour=//example.org` : après la connexion, l'accueil s'ouvre.
- Session expirée pendant la saisie (supprimer le cookie `JSESSIONID`) : le message propose un nouvel onglet ; après la
  connexion, « Réessayer » publie l'avis.
- Sur téléphone et à 320 px de large, rien ne défile horizontalement.

## Exécution

| Scénario | Date | Version | Testeur | Résultat | Remarques |
| --- | --- | --- | --- | --- | --- |
| REC-07-01 | | | | | |
| REC-07-02 | | | | | |
| REC-07-03 | | | | | |
| REC-07-04 | | | | | |
| REC-07-05 | | | | | |
| REC-07-06 | | | | | |
| REC-07-07 | | | | | |
| REC-07-08 | | | | | |
| REC-07-09 | | | | | |
