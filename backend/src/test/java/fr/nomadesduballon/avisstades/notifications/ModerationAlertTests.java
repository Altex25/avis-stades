package fr.nomadesduballon.avisstades.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import fr.nomadesduballon.avisstades.MutableClock;
import fr.nomadesduballon.avisstades.moderation.ModerationQueue;
import fr.nomadesduballon.avisstades.moderation.ModerationQueue.Waiting;
import fr.nomadesduballon.avisstades.users.AccountContacts;
import fr.nomadesduballon.avisstades.users.AccountContacts.Contact;

class ModerationAlertTests {

	private static final Instant EIGHT = Instant.parse("2026-12-26T07:00:00Z");

	private final JavaMailSender mailSender = mock();

	private final ModerationQueue queue = mock();

	private final AccountContacts contacts = mock();

	private final ModerationAlert alert = new ModerationAlert(
			new Mailer(mailSender, "no-reply@example.org", 100, new MutableClock(EIGHT)), queue, contacts,
			"https://example.org/avis-stades", new MutableClock(EIGHT));

	@BeforeEach
	void formATeam() {
		when(contacts.team()).thenReturn(
				List.of(new Contact("Sophie", "sophie@example.org"), new Contact("Karim", "karim@example.org")));
	}

	@Test
	void remindsTheTeamOnlyWhenSomethingWaits() {
		when(queue.waiting(any())).thenReturn(new Waiting(0, 0));

		alert.remindTheTeam();

		verifyNoInteractions(mailSender);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			1 | 0 | 1 avis attend une décision.
			3 | 0 | 3 avis attendent une décision.
			1 | 1 | 1 avis attend une décision, depuis plus de 24 heures.
			3 | 1 | 3 avis attendent une décision, dont 1 depuis plus de 24 heures.
			""")
	void saysHowManyReviewsWait(int reviews, int older, String sentence) {
		when(queue.waiting(EIGHT.minusSeconds(24 * 3600))).thenReturn(new Waiting(reviews, older));

		alert.remindTheTeam();

		ArgumentCaptor<SimpleMailMessage> messages = ArgumentCaptor.captor();
		verify(mailSender, times(2)).send(messages.capture());
		assertThat(messages.getAllValues()).extracting(message -> message.getTo()[0])
			.containsExactly("sophie@example.org", "karim@example.org");
		assertThat(messages.getAllValues().getFirst().getSubject())
			.isEqualTo("Avis Stades, Les Nomades du Ballon : avis à modérer");
		assertThat(messages.getAllValues().getFirst().getText()).isEqualTo("""
				Bonjour Sophie,

				%s

				Espace modération : https://example.org/avis-stades/moderation

				Les Nomades du Ballon
				""".formatted(sentence));
	}

	@Test
	void goesOnWhenOneModeratorCannotBeReached() {
		when(queue.waiting(any())).thenReturn(new Waiting(1, 0));
		doThrow(new MailSendException("Refused")).doNothing().when(mailSender).send(any(SimpleMailMessage.class));

		assertThatNoException().isThrownBy(alert::remindTheTeam);

		verify(mailSender, times(2)).send(any(SimpleMailMessage.class));
	}

}
