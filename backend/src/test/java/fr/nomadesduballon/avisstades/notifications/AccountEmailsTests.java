package fr.nomadesduballon.avisstades.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import fr.nomadesduballon.avisstades.MutableClock;
import fr.nomadesduballon.avisstades.users.RegistrationAttemptedWithExistingEmail;
import fr.nomadesduballon.avisstades.users.SecondFactorCodeRequested;
import fr.nomadesduballon.avisstades.users.VerificationEmailRequested;

class AccountEmailsTests {

	private final JavaMailSender mailSender = mock();

	private final MutableClock clock = new MutableClock(Instant.parse("2026-12-07T10:00:00Z"));

	private final AccountEmails emails = new AccountEmails(mailSender,
			"Les Nomades du Ballon - Avis Stades <no-reply@example.org>", "https://recette.example.org/avis-stades",
			2, clock);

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
