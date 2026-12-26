# Recette US09 · Traiter un signalement

- Issue : #18
- Environnement : recette, https://recette.alexandrepy.fr/avis-stades/ (en local : http://localhost:8080/avis-stades/, Mailpit
  sur http://localhost:8025)
- Prérequis :
  - quatre comptes confirmés avec leurs boîtes de test : Sophie (modératrice, rôle donné depuis l'Administration), Marc (a donné un
    avis sur San Siro, avec un commentaire), Julien et Léa ;
  - Julien et Léa ont signalé l'avis de Marc, avec deux motifs différents et une précision ;
  - Julien a signalé, plus tard, un avis de démonstration.

## Scénarios

| Scénario | Critère | Étapes | Résultat attendu |
| --- | --- | --- | --- |
| REC-09-01 | CA1 | Avec Sophie, ouvrir « Modération » et saisir le code reçu. Lire la file, puis « Examiner » l'avis de Marc. | « À traiter (2) », l'avis de Marc en premier. Sa page montre l'avis complet, « 2 signalements en cours », les motifs et la précision, sans dire qui a signalé. |
| REC-09-02 | CA2 | « Masquer l'avis » sans motivation, puis avec un motif et une motivation. Ouvrir la fiche de San Siro, puis les boîtes de Marc et de Julien. | Sans motivation : « Expliquez votre décision. » Ensuite, retour à la file avec « L'avis est masqué. … ». L'avis et sa note ont disparu de la fiche. Marc reçoit le motif, la motivation et le recours ; Julien et Léa le résultat, sans la motivation. |
| REC-09-03 | CA3 | « Examiner » l'avis de démonstration, puis « Garder l'avis ». | L'avis reste sur sa fiche, la file est vide. Aucun e-mail ne part vers l'auteur fictif ; Julien est prévenu. |
| REC-09-04 | CA4 | « Traités », « Voir l'avis » de Marc, « Rétablir l'avis » sans puis avec une motivation. | L'avis et sa note reviennent sur la fiche. Marc reçoit la motivation. |
| REC-09-05 | CA5 | Ouvrir « Traités ». | Trois décisions, de la plus récente à la plus ancienne, avec la date, le choix, la motivation et « par Sophie ». |
| REC-09-06 | CA6 | Avec Julien, ouvrir `…/moderation`, puis `…/api/moderation/queue`. | « Cet espace est réservé à l'équipe de modération. » L'API répond 403. |
| REC-09-07 | CA7 | Supprimer le compte de Sophie, puis relire « Traités » avec un administrateur. Supprimer ensuite le compte de Marc et relire. | D'abord « par un compte supprimé ». Puis « Motivation effacée avec l'avis », sans lien vers l'avis. |
| REC-09-08 | Accessibilité | Traiter un signalement au clavier seul, puis avec VoiceOver. | File, motifs, erreurs, refus et confirmation sont annoncés ; la décision est possible. |

## Contrôles transverses

- Deux modérateurs sur le même avis : le second à décider lit « La situation a changé pendant votre lecture. … », voit la décision de
  l'autre et garde sa motivation.
- Un signalement arrive pendant la lecture : même message, et le nouveau motif apparaît.
- Un collègue garde l'avis, puis un nouveau signalement arrive : même message, bien que le nombre de signalements soit le même.
- Sophie ne peut pas décider de son propre avis et n'y lit pas les précisions des signalements.
- Un avis avec photos (US10, #19) : elles se voient sur sa page, même quand il est masqué.
- À 8 h, si un avis attend, chaque membre de l'équipe reçoit l'alerte ; sinon, rien.
- Le journal technique ne contient aucune motivation.
- Sur téléphone et à 320 px de large, rien ne défile horizontalement.

## Exécution

| Scénario | Date | Version | Testeur | Résultat | Remarques |
| --- | --- | --- | --- | --- | --- |
| REC-09-01 | | | | | |
| REC-09-02 | | | | | |
| REC-09-03 | | | | | |
| REC-09-04 | | | | | |
| REC-09-05 | | | | | |
| REC-09-06 | | | | | |
| REC-09-07 | | | | | |
| REC-09-08 | | | | | |
