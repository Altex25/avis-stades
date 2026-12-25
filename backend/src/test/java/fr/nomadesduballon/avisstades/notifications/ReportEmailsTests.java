package fr.nomadesduballon.avisstades.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import fr.nomadesduballon.avisstades.MutableClock;
import fr.nomadesduballon.avisstades.moderation.ReportReason;
import fr.nomadesduballon.avisstades.moderation.ReviewReported;
import fr.nomadesduballon.avisstades.stadiums.StadiumDirectory;
import fr.nomadesduballon.avisstades.users.AccountContacts;
import fr.nomadesduballon.avisstades.users.AccountContacts.Contact;
import fr.nomadesduballon.avisstades.users.RegistrationAttemptedWithExistingEmail;

@ExtendWith(OutputCaptureExtension.class)
class ReportEmailsTests {

	private static final UUID REPORTER = UUID.randomUUID();

	private static final UUID STADIUM = UUID.randomUUID();

	private final JavaMailSender mailSender = mock();

	private final AccountContacts contacts = mock();

	private final StadiumDirectory stadiums = mock();

	private final Mailer mailer = new Mailer(mailSender, "no-reply@example.org", 4,
			new MutableClock(Instant.parse("2026-12-25T17:05:00Z")));

	private final ReportEmails emails = new ReportEmails(mailer, contacts, stadiums);

	@BeforeEach
	void knowTheReporter() {
		when(contacts.of(REPORTER)).thenReturn(Optional.of(new Contact("Julien", "julien@example.org")));
		when(stadiums.nameOf(STADIUM)).thenReturn(Optional.of("Stade Bollaert-Delelis"));
	}

	@Test
	void acknowledgesAReport() {
		emails.on(reported(REPORTER));

		ArgumentCaptor<SimpleMailMessage> message = ArgumentCaptor.captor();
		verify(mailSender).send(message.capture());
		assertThat(message.getValue().getTo()).containsExactly("julien@example.org");
		assertThat(message.getValue().getSubject())
			.isEqualTo("Avis Stades, Les Nomades du Ballon : signalement bien reçu");
		assertThat(message.getValue().getText()).isEqualTo("""
				Bonjour Julien,

				Le 25 décembre 2026 à 18 h 05, vous avez signalé un avis sur ce stade : Stade Bollaert-Delelis. Motif : propos injurieux.

				La modération va l'examiner. L'avis reste visible jusqu'à sa décision. Son auteur ne saura pas que le signalement vient de vous.

				Si vous n'êtes pas à l'origine de ce signalement, prévenez le bureau de l'association.

				Les Nomades du Ballon
				""");
	}

	@Test
	void sendsNothingToADeletedAccount() {
		emails.on(reported(UUID.randomUUID()));

		verifyNoInteractions(mailSender);
	}

	@Test
	void keepsHalfOfTheCeilingForOtherEmails(CapturedOutput output) {
		for (int report = 0; report < 3; report++) {
			emails.on(reported(REPORTER));
		}
		verify(mailSender, times(2)).send(any(SimpleMailMessage.class));
		assertThat(output.getAll()).contains("E-mail not sent").doesNotContain("julien@example.org");

		new AccountEmails(mailer, "https://example.org")
			.on(new RegistrationAttemptedWithExistingEmail("Marc", "marc@example.org"));

		verify(mailSender, times(3)).send(any(SimpleMailMessage.class));
	}

	@Test
	void keepsTheAddressOutOfDescriptions() {
		assertThat(new Contact("Julien", "julien@example.org").toString()).doesNotContain("julien@example.org");
	}

	private static ReviewReported reported(UUID reporter) {
		return new ReviewReported(reporter, STADIUM, ReportReason.OFFENSIVE,
				Instant.parse("2026-12-25T17:05:00Z"));
	}

}
