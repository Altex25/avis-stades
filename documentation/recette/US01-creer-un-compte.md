# Recette US01 · Créer un compte et vérifier son e-mail

- Issue : #7
- Environnement : recette, https://recette.alexandrepy.fr/avis-stades/
- Prérequis : une adresse e-mail de test à laquelle le testeur a accès ; aucun compte existant pour cette adresse,
  sauf mention contraire.

| Scénario | Critère | Étapes | Résultat attendu |
| --- | --- | --- | --- |
| REC-01-01 | CA1 | Ouvrir « Créer un compte ». Saisir un pseudo libre, l'adresse de test, le mot de passe `Tribune-Nord7`, cocher les conditions d'utilisation, valider. | Le message « Vérifiez votre boîte de réception » s'affiche et reçoit le focus. Un e-mail de « Les Nomades du Ballon - Avis Stades », intitulé « Avis Stades, Les Nomades du Ballon : confirmez votre adresse e-mail », arrive, avec un lien valable 24 heures qui pointe directement vers la recette. |
| REC-01-02 | CA2 | Ouvrir le lien reçu à l'étape précédente, moins de 24 heures après l'inscription, puis cliquer sur « Confirmer mon adresse ». | Rien n'est confirmé avant le clic. Après le clic, la page indique « Votre adresse e-mail est confirmée : votre compte est activé. » |
| REC-01-03 | CA3 | Rouvrir le même lien et cliquer sur « Confirmer mon adresse ». Puis faire de même avec un lien dont le jeton a été modifié à la main. | Dans les deux cas : « Ce lien n'est plus valable », avec un lien « Demandez un nouveau lien » qui ouvre le formulaire de nouveau lien. Un nouveau lien demandé pour un compte non confirmé arrive par e-mail et rend l'ancien inutilisable. |
| REC-01-04 | CA4 | S'inscrire avec un autre pseudo mais l'adresse de REC-01-01, en changeant la casse (par exemple en majuscules). | La page affiche exactement le même message qu'en REC-01-01. Aucun nouveau compte n'est créé ; l'adresse reçoit l'e-mail « Avis Stades, Les Nomades du Ballon : tentative d'inscription avec votre adresse ». |
| REC-01-05 | CA5 | Saisir le mot de passe `motdepasse`, remplir les autres champs, valider. Recommencer au clavier seul avec un lecteur d'écran (NVDA ou VoiceOver). | L'erreur « Mot de passe trop faible » s'affiche sous le champ, qui est marqué invalide et relié au message. Le résumé des erreurs reçoit le focus et est annoncé ; son lien ramène au champ. |

## Contrôles transverses

- Au clavier seul, tout le parcours est réalisable : lien d'évitement, champs, case à cocher, bouton, liens.
- Le bandeau « Environnement de test » est affiché en recette, et la réponse HTTP porte l'en-tête
  `X-Robots-Tag: noindex, nofollow`.
- Après dix inscriptions en une heure depuis la même connexion, la onzième est refusée avec le message
  « Trop de tentatives depuis votre connexion ».
- Une même adresse ne reçoit pas plus de trois e-mails par jour, même en demandant plusieurs nouveaux liens.
- Un mot de passe de plus de 72 octets (par exemple une longue phrase accentuée) est refusé avec le message
  « Mot de passe trop long », sans erreur du service.

## Exécution

| Scénario | Date | Version | Testeur | Résultat | Remarques |
| --- | --- | --- | --- | --- | --- |
| REC-01-01 | 07/12/2026 | 0.3.0-SNAPSHOT (aa60b7d) | Alexandre | Conforme | Message affiché et focalisé ; e-mail reçu de « Les Nomades du Ballon - Avis Stades » avec le sujet attendu. Premiers envois refusés par Brevo (adresse IP de Clever non autorisée), corrigé en autorisant les plages de sortie de Clever Cloud dans Brevo. |
| REC-01-02 | 07/12/2026 | 0.3.0-SNAPSHOT (aa60b7d) | Alexandre | Conforme | Lien rouvert sans clic : rien n'est confirmé. Après le clic, message affiché et focalisé, jeton retiré de l'adresse. Lien de l'e-mail direct vers la recette, sans redirection Brevo. |
| REC-01-03 | 08/12/2026 | 0.3.0-SNAPSHOT (aa60b7d) | Alexandre | Conforme | Lien déjà utilisé et jeton modifié refusés, message focalisé avec le lien vers le formulaire de nouveau lien. Nouveau lien reçu pour un compte non confirmé ; l'ancien est refusé. |
| REC-01-04 | 08/12/2026 | 0.3.0-SNAPSHOT (aa60b7d) | Alexandre | Conforme | Même message qu'en REC-01-01 ; aucun nouveau compte ; e-mail « tentative d'inscription » reçu. |
| REC-01-05 | 08/12/2026 | 0.3.0-SNAPSHOT (aa60b7d) | Alexandre | Conforme | Erreur sous le champ, champ invalide relié au message, résumé focalisé et annoncé ; vérifié au clavier avec un lecteur d'écran. |
