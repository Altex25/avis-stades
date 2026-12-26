package fr.nomadesduballon.avisstades.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import fr.nomadesduballon.avisstades.MutableClock;
import fr.nomadesduballon.avisstades.users.AccountDeletionEmailRequested;
import fr.nomadesduballon.avisstades.users.AccountRoleChanged;
import fr.nomadesduballon.avisstades.users.RegistrationAttemptedWithExistingEmail;
import fr.nomadesduballon.avisstades.users.SecondFactorCodeRequested;
import fr.nomadesduballon.avisstades.users.VerificationEmailRequested;

class AccountEmailsTests {

	private final JavaMailSender mailSender = mock();

	private final MutableClock clock = new MutableClock(Instant.parse("2026-12-07T10:00:00Z"));

	private final AccountEmails emails = new AccountEmails(
			new Mailer(mailSender, "Les Nomades du Ballon - Avis Stades <no-reply@example.org>", 2, clock),
			"https://recette.example.org/avis-stades");

	@Test
	void sendsTheVerificationLinkOnBehalfOfTheAssociation() {
		emails.on(new VerificationEmailRequested("Julien", "julien@example.org",
				"https://recette.example.org/avis-stades/verification?jeton=abc"));

		SimpleMailMessage message = sent();
		assertThat(message.getTo()).containsExactly("julien@example.org");
		assertThat(message.getFrom()).isEqualTo("Les Nomades du Ballon - Avis Stades <no-reply@example.org>");
		assertThat(message.getSubject()).contains("Les Nomades du Ballon").contains("confirmez votre adresse e-mail");
		assertThat(message.getText()).contains("Bonjour Julien")
			.contains("https://recette.example.org/avis-stades/verification?jeton=abc")
			.contains("saisissez le mot de passe choisi à l'inscription")
			.contains("Confirmer mon adresse")
			.contains("24 heures");
	}

	@Test
	void warnsTheOwnerOfAnExistingAccount() {
		emails.on(new RegistrationAttemptedWithExistingEmail("Julien", "julien@example.org"));

		SimpleMailMessage message = sent();
		assertThat(message.getTo()).containsExactly("julien@example.org");
		assertThat(message.getText()).contains("déjà un compte").contains("https://recette.example.org/avis-stades/");
	}

	@Test
	void stopsAtTheDailyCeilingUntilTheNextDay() {
		for (int attempt = 0; attempt < 3; attempt++) {
			emails.on(new RegistrationAttemptedWithExistingEmail("Julien", "julien@example.org"));
		}
		verify(mailSender, times(2)).send(any(SimpleMailMessage.class));

		clock.advance(Duration.ofDays(1));
		emails.on(new RegistrationAttemptedWithExistingEmail("Julien", "julien@example.org"));
		verify(mailSender, times(3)).send(any(SimpleMailMessage.class));
	}

	@Test
	void sendsOneTimeCodesEvenOnceTheDailyCeilingIsReached() {
		for (int attempt = 0; attempt < 3; attempt++) {
			emails.on(new RegistrationAttemptedWithExistingEmail("Julien", "julien@example.org"));
		}

		emails.on(new SecondFactorCodeRequested("Sophie", "sophie@example.org", "482913"));

		verify(mailSender, times(3)).send(any(SimpleMailMessage.class));
	}

	@Test
	void tellsAMemberTheirNewRole() {
		emails.on(roleChanged("MODERATOR", "MEMBER"));

		SimpleMailMessage message = sent();
		assertThat(message.getTo()).containsExactly("sophie@example.org");
		assertThat(message.getSubject()).isEqualTo("Avis Stades, Les Nomades du Ballon : votre rôle a changé");
		assertThat(message.getText()).isEqualTo("""
				Bonjour Sophie,

				Le 8 décembre 2026 à 14 h 02, un administrateur de l'association vous a donné le rôle membre sur Avis Stades.
				Vous pouvez donner et signaler des avis ; vous n'avez plus accès à la modération ni à l'administration.

				Si vous ne vous attendiez pas à ce changement, prévenez le bureau de l'association.

				Les Nomades du Ballon
				""");
	}

	@Test
	void tellsAModeratorTheirNewRoleAndTheCode() {
		emails.on(roleChanged("MEMBER", "MODERATOR"));

		assertThat(sent().getText()).contains("vous a donné le rôle modérateur sur Avis Stades.\n"
				+ "Vous pouvez traiter les signalements et les avis en attente. Un code à usage unique vous sera envoyé "
				+ "par e-mail pour ouvrir l'espace modération.\n");
	}

	@Test
	void tellsAnAdministratorTheirNewRoleAndTheCode() {
		emails.on(roleChanged("MODERATOR", "ADMIN"));

		assertThat(sent().getText()).contains("vous a donné le rôle administrateur sur Avis Stades.\n"
				+ "Vous pouvez modérer et gérer les rôles des comptes. Un code à usage unique vous sera envoyé par "
				+ "e-mail pour ouvrir l'administration.\n");
	}

	@Test
	void sendsTheRoleNoticeEvenAboveTheDailyCeiling() {
		for (int attempt = 0; attempt < 3; attempt++) {
			emails.on(new RegistrationAttemptedWithExistingEmail("Julien", "julien@example.org"));
		}

		emails.on(roleChanged("MEMBER", "MODERATOR"));

		verify(mailSender, times(3)).send(any(SimpleMailMessage.class));
	}

	@Test
	void keepsTheAddressOutOfTheRoleChangeDescription() {
		assertThat(roleChanged("MEMBER", "ADMIN").toString()).doesNotContain("sophie@example.org");
	}

	@Test
	void confirmsTheDeletion() {
		emails.on(new AccountDeletionEmailRequested("Marc", "marc@example.org", Instant.parse("2026-12-17T17:30:00Z")));

		SimpleMailMessage message = sent();
		assertThat(message.getTo()).containsExactly("marc@example.org");
		assertThat(message.getSubject())
			.isEqualTo("Avis Stades, Les Nomades du Ballon : votre compte a été supprimé");
		assertThat(message.getText()).isEqualTo("""
				Bonjour Marc,

				Le 17 décembre 2026 à 18 h 30, votre compte Avis Stades a été supprimé à votre demande, avec tout ce qui y était rattaché. Seuls vos signalements d'avis et, si vous avez modéré, vos décisions sont conservés, sans lien avec vous.

				Vous pouvez créer un nouveau compte avec la même adresse quand vous le souhaitez. Votre pseudo restera indisponible pendant 7 jours.

				Si vous n'êtes pas à l'origine de cette suppression, prévenez le bureau de l'association.

				Les Nomades du Ballon
				""");
	}

	@Test
	void sendsTheDeletionConfirmationEvenAboveTheDailyCeiling() {
		for (int attempt = 0; attempt < 3; attempt++) {
			emails.on(new RegistrationAttemptedWithExistingEmail("Julien", "julien@example.org"));
		}

		emails.on(new AccountDeletionEmailRequested("Marc", "marc@example.org", clock.instant()));

		verify(mailSender, times(3)).send(any(SimpleMailMessage.class));
	}

	@Test
	void keepsTheAddressOutOfADeliveryFailure() {
		doThrow(new MailSendException("550 5.1.1 <marc@example.org>: Recipient address rejected")).when(mailSender)
			.send(any(SimpleMailMessage.class));

		assertThatThrownBy(() -> emails
			.on(new AccountDeletionEmailRequested("Marc", "marc@example.org", clock.instant())))
			.hasMessageNotContaining("marc@example.org")
			.hasNoCause();
	}

	private static AccountRoleChanged roleChanged(String previousRole, String newRole) {
		return new AccountRoleChanged(UUID.randomUUID(), "Sophie", "sophie@example.org", previousRole, newRole,
				Instant.parse("2026-12-08T13:02:00Z"));
	}

	@Test
	void keepsTheVerificationLinkOutOfTheEventDescription() {
		assertThat(new VerificationEmailRequested("Julien", "julien@example.org", "https://x/verification?jeton=abc"))
			.hasToString("VerificationEmailRequested[pseudo=Julien]");
	}

	private SimpleMailMessage sent() {
		ArgumentCaptor<SimpleMailMessage> message = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(mailSender).send(message.capture());
		return message.getValue();
	}

}
