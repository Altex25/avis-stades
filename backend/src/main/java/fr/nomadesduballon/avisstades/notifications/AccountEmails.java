package fr.nomadesduballon.avisstades.notifications;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import fr.nomadesduballon.avisstades.users.RegistrationAttemptedWithExistingEmail;
import fr.nomadesduballon.avisstades.users.SecondFactorCodeRequested;
import fr.nomadesduballon.avisstades.users.VerificationEmailRequested;

/**
 * Sends the e-mails of the account life cycle once the transaction that requested them has committed, within a
 * daily ceiling kept below the quota of the e-mail provider. One-time codes are counted but always sent: anyone can
 * trigger the other e-mails, and reaching the ceiling must not lock the team out of moderation.
 */
@Component
class AccountEmails {

	private static final Logger LOG = LoggerFactory.getLogger(AccountEmails.class);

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
		mailSender.send(message);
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
