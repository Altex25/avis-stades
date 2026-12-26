package fr.nomadesduballon.avisstades.notifications;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import fr.nomadesduballon.avisstades.users.AccountDeletionEmailRequested;
import fr.nomadesduballon.avisstades.users.AccountRoleChanged;
import fr.nomadesduballon.avisstades.users.RegistrationAttemptedWithExistingEmail;
import fr.nomadesduballon.avisstades.users.SecondFactorCodeRequested;
import fr.nomadesduballon.avisstades.users.VerificationEmailRequested;

/**
 * Sends the e-mails of the account life cycle once the transaction that requested them has committed. One-time codes,
 * notices of a new role and confirmations of a deletion are sent whatever the daily ceiling: anyone can trigger the
 * other e-mails, and reaching the ceiling must neither lock the team out of moderation nor hide a change of role or a
 * deletion from the holder of the account.
 */
@Component
class AccountEmails {

	private static final DateTimeFormatter CHANGE_DATE = DateTimeFormatter
		.ofPattern("d MMMM yyyy 'à' HH 'h' mm", Locale.FRENCH)
		.withZone(ZoneId.of("Europe/Paris"));

	private final Mailer mailer;

	private final String baseUrl;

	AccountEmails(Mailer mailer, @Value("${app.base-url}") String baseUrl) {
		this.mailer = mailer;
		this.baseUrl = baseUrl;
	}

	@Async
	@TransactionalEventListener
	void on(VerificationEmailRequested event) {
		mailer.send(event.email(), "Avis Stades, Les Nomades du Ballon : confirmez votre adresse e-mail", """
				Bonjour %s,

				Vous venez de créer un compte sur Avis Stades, la plateforme d'avis sur les stades de l'association
				Les Nomades du Ballon. Pour l'activer, ouvrez ce lien, saisissez le mot de passe choisi à l'inscription,
				puis cliquez sur « Confirmer mon adresse » :
				%s

				Ce lien est valable 24 heures et ne peut servir qu'une fois.
				Si vous n'avez pas créé de compte, ignorez ce message : aucun compte ne sera activé et l'inscription
				sera effacée sous 7 jours.

				Les Nomades du Ballon
				""".formatted(event.pseudo(), event.verificationLink()));
	}

	@Async
	@TransactionalEventListener
	void on(SecondFactorCodeRequested event) {
		mailer.sendRegardlessOfCeiling(event.email(), "Avis Stades, Les Nomades du Ballon : votre code de confirmation", """
				Bonjour %s,

				Voici votre code pour confirmer votre connexion à l'espace de modération ou d'administration
				d'Avis Stades :

				%s

				Ce code est valable 5 minutes et ne peut servir qu'une fois.
				Si vous n'êtes pas à l'origine de cette demande, prévenez un administrateur de l'association.

				Les Nomades du Ballon
				""".formatted(event.pseudo(), event.code()));
	}

	@Async
	@TransactionalEventListener
	void on(AccountRoleChanged event) {
		mailer.sendRegardlessOfCeiling(event.email(), "Avis Stades, Les Nomades du Ballon : votre rôle a changé", """
				Bonjour %s,

				Le %s, un administrateur de l'association vous a donné le rôle %s sur Avis Stades.
				%s

				Si vous ne vous attendiez pas à ce changement, prévenez le bureau de l'association.

				Les Nomades du Ballon
				""".formatted(event.pseudo(), CHANGE_DATE.format(event.changedAt()), roleName(event.newRole()),
				roleRights(event.newRole())));
	}

	@Async
	@TransactionalEventListener
	void on(AccountDeletionEmailRequested event) {
		mailer.sendRegardlessOfCeiling(event.email(), "Avis Stades, Les Nomades du Ballon : votre compte a été supprimé", """
				Bonjour %s,

				Le %s, votre compte Avis Stades a été supprimé à votre demande, avec tout ce qui y était rattaché. Seuls vos signalements d'avis et, si vous avez modéré, vos décisions sont conservés, sans lien avec vous.

				Vous pouvez créer un nouveau compte avec la même adresse quand vous le souhaitez. Votre pseudo restera indisponible pendant 7 jours.

				Si vous n'êtes pas à l'origine de cette suppression, prévenez le bureau de l'association.

				Les Nomades du Ballon
				""".formatted(event.pseudo(), CHANGE_DATE.format(event.deletedAt())));
	}

	private static String roleName(String role) {
		return switch (role) {
			case "ADMIN" -> "administrateur";
			case "MODERATOR" -> "modérateur";
			default -> "membre";
		};
	}

	private static String roleRights(String role) {
		return switch (role) {
			case "ADMIN" -> "Vous pouvez modérer et gérer les rôles des comptes. Un code à usage unique vous sera envoyé "
					+ "par e-mail pour ouvrir l'administration.";
			case "MODERATOR" -> "Vous pouvez traiter les signalements et les avis en attente. Un code à usage unique "
					+ "vous sera envoyé par e-mail pour ouvrir l'espace modération.";
			default -> "Vous pouvez donner et signaler des avis ; vous n'avez plus accès à la modération ni à "
					+ "l'administration.";
		};
	}

	@Async
	@TransactionalEventListener
	void on(RegistrationAttemptedWithExistingEmail event) {
		mailer.send(event.email(), "Avis Stades, Les Nomades du Ballon : tentative d'inscription avec votre adresse", """
				Bonjour %s,

				Quelqu'un vient d'essayer de créer un compte Avis Stades avec votre adresse e-mail, qui a déjà un compte.
				Si c'est vous, connectez-vous à votre compte existant : %s
				Sinon, vous pouvez ignorer ce message, votre compte n'a pas été modifié.

				Les Nomades du Ballon
				""".formatted(event.pseudo(), baseUrl + "/"));
	}

}
