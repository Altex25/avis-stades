# Recette US08 · Signaler un avis

- Issue : #17
- Environnement : recette, https://recette.alexandrepy.fr/avis-stades/ (en local : http://localhost:8080/avis-stades/, Mailpit
  sur http://localhost:8025)
- Prérequis :
  - deux comptes supporters confirmés, A et B, avec leurs boîtes de test ; B a donné un avis sur San Siro ;
  - accès à la console PostgreSQL et au journal de l'application.
- Jouer les scénarios dans l'ordre : REC-08-06 supprime le compte A.
- Depuis US09 (#18), les signalements se lisent aussi dans la file de modération, sans le nom de qui a signalé.

## Scénarios

| Scénario | Critère | Étapes | Résultat attendu |
| --- | --- | --- | --- |
| REC-08-01 | CA1 | Avec A, sur la fiche de San Siro, « Signaler » l'avis de B. Envoyer sans motif, puis avec « Autre » sans précision, puis avec « Faux avis ». Lire la boîte de A, puis : `SELECT reason, status FROM report ORDER BY created_at DESC LIMIT 1;` | Les deux premiers envois affichent les erreurs reliées aux champs. Le troisième ramène à la fiche : « Votre signalement est transmis à la modération. Un e-mail vous le confirme. » L'e-mail cite San Siro et le motif, ni l'avis ni la précision. La base donne `FAKE`, `PENDING`. |
| REC-08-02 | CA2 | Avec A, signaler de nouveau le même avis. | « Vous avez déjà signalé cet avis. La modération va l'examiner. » Un seul signalement en base. |
| REC-08-03 | CA3 | Avec B, ouvrir la fiche de San Siro, puis l'adresse `…/avis/<identifiant>/signalement` de son propre avis. | Pas de « Signaler » sous son avis. À l'adresse directe : « C'est votre avis : vous ne pouvez pas le signaler. » |
| REC-08-04 | CA4 | Sans être connecté, cliquer sur « Signaler » sous l'avis de B, puis se connecter avec A. | La connexion s'ouvre, puis la page de signalement de cet avis. |
| REC-08-05 | CA5 | Avec A, faire plus de 10 tentatives en une heure, sur plusieurs avis de démonstration. | À la onzième : « Vous avez envoyé beaucoup de signalements en peu de temps. Réessayez dans une heure. » |
| REC-08-06 | CA6 | Exécuter REC-04-03 de l'US04 : supprimer le compte A, puis `SELECT reason, status, reporter_id FROM report;` | Les signalements de A sont toujours là, `reporter_id` est vide. |
| REC-08-07 | Accessibilité | Signaler un avis au clavier seul, puis avec VoiceOver. | Motifs, précision, erreurs et confirmation sont annoncés ; l'envoi est possible. |

## Contrôles transverses

- B ne voit nulle part que son avis a été signalé, ni par qui. L'avis reste visible.
- Le journal donne l'avis, le signalement et le motif, jamais le compte ni la précision.
- Réseau coupé à l'envoi : la saisie reste à l'écran et « Réessayer » l'envoie.
- Après l'envoi, le bouton Retour ne rouvre pas le formulaire.
- Sur téléphone et à 320 px de large, rien ne défile horizontalement.

## Exécution

| Scénario | Date | Version | Testeur | Résultat | Remarques |
| --- | --- | --- | --- | --- | --- |
| REC-08-01 | | | | | |
| REC-08-02 | | | | | |
| REC-08-03 | | | | | |
| REC-08-04 | | | | | |
| REC-08-05 | | | | | |
| REC-08-06 | | | | | |
| REC-08-07 | | | | | |
