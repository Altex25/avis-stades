package fr.nomadesduballon.avisstades.notifications;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import fr.nomadesduballon.avisstades.users.AccountDeletionEmailRequested;
import fr.nomadesduballon.avisstades.users.AccountRoleChanged;
import fr.nomadesduballon.avisstades.users.RegistrationAttemptedWithExistingEmail;
import fr.nomadesduballon.avisstades.users.SecondFactorCodeRequested;
import fr.nomadesduballon.avisstades.users.VerificationEmailRequested;

/**
 * Sends the e-mails of the account life cycle once the transaction that requested them has committed, within a
 * daily ceiling kept below the quota of the e-mail provider. One-time codes, notices of a new role and confirmations of a
 * deletion are counted but always sent: anyone can trigger the other e-mails, and reaching the ceiling must neither
 * lock the team out of moderation nor hide a change of role or a deletion from the holder of the account. A delivery
 * failure is logged and rethrown without the message of the mail server, which often quotes the address.
 */
@Component
class AccountEmails {

	private static final Logger LOG = LoggerFactory.getLogger(AccountEmails.class);

	private static final DateTimeFormatter CHANGE_DATE = DateTimeFormatter
		.ofPattern("d MMMM yyyy 'à' HH 'h' mm", Locale.FRENCH)
		.withZone(ZoneId.of("Europe/Paris"));

	private final JavaMailSender mailSender;

	private final String from;

	private final String baseUrl;

	private final int dailyCeiling;

	private final Clock clock;

	private LocalDate day;

	private int sentToday;

	AccountEmails(JavaMailSender mailSender, @Value("${app.mail.from}") String from,
			@Value("${app.base-url}") String baseUrl, @Value("${app.mail.daily-ceiling:250}") int dailyCeiling,
			Clock clock) {
		this.mailSender = mailSender;
		this.from = from;
		this.baseUrl = baseUrl;
		this.dailyCeiling = dailyCeiling;
		this.clock = clock;
	}

	@ApplicationModuleListener
	void on(VerificationEmailRequested event) {
		send(event.email(), "Avis Stades, Les Nomades du Ballon : confirmez votre adresse e-mail", """
				Bonjour %s,

				Vous venez de créer un compte sur Avis Stades, la plateforme d'avis sur les stades de l'association
				Les Nomades du Ballon. Pour l'activer, ouvrez ce lien puis cliquez sur « Confirmer mon adresse » :
				%s

				Ce lien est valable 24 heures et ne peut servir qu'une fois.
				Si vous n'avez pas créé de compte, ignorez ce message : aucun compte ne sera activé et l'inscription
				sera effacée sous 7 jours.

				Les Nomades du Ballon
				""".formatted(event.pseudo(), event.verificationLink()));
	}

	@ApplicationModuleListener
	void on(SecondFactorCodeRequested event) {
		sendRegardlessOfCeiling(event.email(), "Avis Stades, Les Nomades du Ballon : votre code de confirmation", """
				Bonjour %s,

				Voici votre code pour confirmer votre connexion à l'espace de modération ou d'administration
				d'Avis Stades :

				%s

				Ce code est valable 5 minutes et ne peut servir qu'une fois.
				Si vous n'êtes pas à l'origine de cette demande, prévenez un administrateur de l'association.

				Les Nomades du Ballon
				""".formatted(event.pseudo(), event.code()));
	}

	@ApplicationModuleListener
	void on(AccountRoleChanged event) {
		sendRegardlessOfCeiling(event.email(), "Avis Stades, Les Nomades du Ballon : votre rôle a changé", """
				Bonjour %s,

				Le %s, un administrateur de l'association vous a donné le rôle %s sur Avis Stades.
				%s

				Si vous ne vous attendiez pas à ce changement, prévenez le bureau de l'association.

				Les Nomades du Ballon
				""".formatted(event.pseudo(), CHANGE_DATE.format(event.changedAt()), roleName(event.newRole()),
				roleRights(event.newRole())));
	}

	@ApplicationModuleListener
	void on(AccountDeletionEmailRequested event) {
		sendRegardlessOfCeiling(event.email(), "Avis Stades, Les Nomades du Ballon : votre compte a été supprimé", """
				Bonjour %s,

				Le %s, votre compte Avis Stades a été supprimé à votre demande, avec tout ce qui y était rattaché.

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

	@ApplicationModuleListener
	void on(RegistrationAttemptedWithExistingEmail event) {
		send(event.email(), "Avis Stades, Les Nomades du Ballon : tentative d'inscription avec votre adresse", """
				Bonjour %s,

				Quelqu'un vient d'essayer de créer un compte Avis Stades avec votre adresse e-mail, qui a déjà un compte.
				Si c'est vous, connectez-vous à votre compte existant : %s
				Sinon, vous pouvez ignorer ce message, votre compte n'a pas été modifié.

				Les Nomades du Ballon
				""".formatted(event.pseudo(), baseUrl + "/"));
	}

	private void send(String to, String subject, String text) {
		if (!withinDailyCeiling()) {
			LOG.warn("E-mail not sent: daily ceiling of {} e-mails reached", dailyCeiling);
			return;
		}
		mail(to, subject, text);
	}

	private void sendRegardlessOfCeiling(String to, String subject, String text) {
		withinDailyCeiling();
		mail(to, subject, text);
	}

	private void mail(String to, String subject, String text) {
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(from);
		message.setTo(to);
		message.setSubject(subject);
		message.setText(text);
		try {
			mailSender.send(message);
		}
		catch (MailException exception) {
			EmailNotSentException failure = new EmailNotSentException(exception);
			LOG.warn(failure.getMessage());
			throw failure;
		}
	}

	private synchronized boolean withinDailyCeiling() {
		LocalDate today = LocalDate.ofInstant(Instant.now(clock), ZoneOffset.UTC);
		if (!today.equals(day)) {
			day = today;
			sentToday = 0;
		}
		if (sentToday >= dailyCeiling) {
			return false;
		}
		sentToday++;
		return true;
	}

}
