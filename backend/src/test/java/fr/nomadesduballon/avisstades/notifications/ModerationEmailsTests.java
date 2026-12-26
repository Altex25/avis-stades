package fr.nomadesduballon.avisstades.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import fr.nomadesduballon.avisstades.MutableClock;
import fr.nomadesduballon.avisstades.moderation.DecisionNotices;
import fr.nomadesduballon.avisstades.moderation.DecisionNotices.Notice;
import fr.nomadesduballon.avisstades.moderation.DecisionOutcome;
import fr.nomadesduballon.avisstades.moderation.ReportReason;
import fr.nomadesduballon.avisstades.moderation.ReportedReviewRemoved;
import fr.nomadesduballon.avisstades.moderation.ReviewModerated;
import fr.nomadesduballon.avisstades.moderation.ReviewRemoved;
import fr.nomadesduballon.avisstades.stadiums.StadiumDirectory;
import fr.nomadesduballon.avisstades.users.AccountContacts;
import fr.nomadesduballon.avisstades.users.AccountContacts.Contact;

@ExtendWith(OutputCaptureExtension.class)
class ModerationEmailsTests {

	private static final UUID DECISION = UUID.randomUUID();

	private static final UUID AUTHOR = UUID.randomUUID();

	private static final UUID JULIEN = UUID.randomUUID();

	private static final UUID LEA = UUID.randomUUID();

	private static final UUID STADIUM = UUID.randomUUID();

	private final JavaMailSender mailSender = mock();

	private final AccountContacts contacts = mock();

	private final StadiumDirectory stadiums = mock();

	private final DecisionNotices notices = mock();

	private final ModerationEmails emails = emails(100);

	private ModerationEmails emails(int ceiling) {
		Mailer mailer = new Mailer(mailSender, "no-reply@example.org", ceiling,
				new MutableClock(Instant.parse("2026-12-26T09:15:00Z")));
		return new ModerationEmails(mailer, notices, contacts, stadiums, "https://example.org/avis-stades");
	}

	@BeforeEach
	void knowEveryone() {
		when(contacts.of(AUTHOR)).thenReturn(Optional.of(new Contact("Marc", "marc@example.org")));
		when(contacts.of(JULIEN)).thenReturn(Optional.of(new Contact("Julien", "julien@example.org")));
		when(contacts.of(LEA)).thenReturn(Optional.of(new Contact("Lea", "lea@example.org")));
		when(stadiums.nameOf(STADIUM)).thenReturn(Optional.of("San Siro"));
	}

	@Test
	void tellsTheAuthorWhyTheReviewIsHidden() {
		decided(DecisionOutcome.HIDDEN, ReportReason.OFFENSIVE, "Insulte le personnel.", JULIEN);

		emails.tellTheAuthor(new ReviewModerated(DECISION));

		SimpleMailMessage message = sent(1).getFirst();
		assertThat(message.getTo()).containsExactly("marc@example.org");
		assertThat(message.getSubject()).isEqualTo("Avis Stades, Les Nomades du Ballon : votre avis a été masqué");
		assertThat(message.getText()).isEqualTo(
				"""
						Bonjour Marc,

						Le 26 décembre 2026 à 10 h 15, la modération a masqué votre avis sur ce stade : San Siro (visite du 9 novembre 2026).

						Motif : propos injurieux. Il enfreint nos conditions d'utilisation, partie « Avis publiés » : https://example.org/avis-stades/conditions-utilisation
						Explication de la modération : Insulte le personnel.

						Cette décision a été prise par une personne, à la suite d'un signalement, sans outil automatique. Votre avis n'est plus visible et ne compte plus dans les moyennes, sans limite de durée.

						Si vous n'êtes pas d'accord, écrivez au bureau de l'association, qui réexaminera votre avis. Vous pouvez aussi saisir la justice.

						Les Nomades du Ballon
						""");
	}

	@Test
	void tellsTheAuthorThatTheReviewIsBack() {
		decided(DecisionOutcome.RESTORED, null, "Billet fourni.");

		emails.tellTheAuthor(new ReviewModerated(DECISION));

		SimpleMailMessage message = sent(1).getFirst();
		assertThat(message.getSubject())
			.isEqualTo("Avis Stades, Les Nomades du Ballon : votre avis est de nouveau en ligne");
		assertThat(message.getText()).isEqualTo(
				"""
						Bonjour Marc,

						Le 26 décembre 2026 à 10 h 15, la modération a remis en ligne votre avis sur ce stade : San Siro (visite du 9 novembre 2026).

						Explication de la modération : Billet fourni.

						Les Nomades du Ballon
						""");
	}

	@Test
	void saysNothingToTheAuthorOfAReviewThatIsKept() {
		decided(DecisionOutcome.KEPT, null, null, JULIEN);

		emails.tellTheAuthor(new ReviewModerated(DECISION));

		verifyNoInteractions(mailSender);
	}

	@Test
	void tellsTheAuthorEvenAboveTheCeiling() {
		decided(DecisionOutcome.HIDDEN, ReportReason.FAKE, "Faux.");

		emails(0).tellTheAuthor(new ReviewModerated(DECISION));

		sent(1);
	}

	@Test
	void tellsEachReporterWithoutTheStatement() {
		decided(DecisionOutcome.HIDDEN, ReportReason.OFFENSIVE, "Insulte le personnel.", JULIEN, LEA,
				UUID.randomUUID());

		emails.tellTheReporters(new ReviewModerated(DECISION));

		List<SimpleMailMessage> messages = sent(2);
		assertThat(messages).extracting(message -> message.getTo()[0])
			.containsExactly("julien@example.org", "lea@example.org");
		assertThat(messages.getFirst().getSubject())
			.isEqualTo("Avis Stades, Les Nomades du Ballon : votre signalement a été traité");
		assertThat(messages.getFirst().getText()).isEqualTo(
				"""
						Bonjour Julien,

						Vous aviez signalé un avis sur ce stade : San Siro. La modération l'a examiné et a décidé de le masquer.

						Cette décision a été prise par une personne. Si vous n'êtes pas d'accord, écrivez au bureau de l'association.

						Les Nomades du Ballon
						""");
	}

	@Test
	void tellsReportersThatTheReviewStays() {
		decided(DecisionOutcome.KEPT, null, "Conforme", JULIEN);

		emails.tellTheReporters(new ReviewModerated(DECISION));

		assertThat(sent(1).getFirst().getText()).contains("a décidé de le laisser en ligne.").doesNotContain("Conforme");
	}

	@Test
	void goesOnWhenOneReporterCannotBeReached(CapturedOutput output) {
		decided(DecisionOutcome.KEPT, null, null, JULIEN, LEA);
		doThrow(new MailSendException("Refused julien@example.org")).when(mailSender)
			.send(argThat((SimpleMailMessage message) -> message != null
					&& "julien@example.org".equals(message.getTo()[0])));

		assertThatNoException().isThrownBy(() -> emails.tellTheReporters(new ReviewModerated(DECISION)));

		assertThat(sent(2).getLast().getTo()).containsExactly("lea@example.org");
		assertThat(output.getAll()).contains(DECISION.toString()).doesNotContain("julien@example.org");
	}

	@Test
	void sendsNothingOnceTheReviewIsErased() {
		when(notices.of(DECISION)).thenReturn(Optional.empty());

		emails.tellTheAuthor(new ReviewModerated(DECISION));
		emails.tellTheReporters(new ReviewModerated(DECISION));

		verifyNoInteractions(mailSender);
	}

	@Test
	void tellsTheAuthorWhyTheReviewIsDeleted() {
		emails(0).tellTheAuthor(removed(false));

		SimpleMailMessage message = sent(1).getFirst();
		assertThat(message.getTo()).containsExactly("marc@example.org");
		assertThat(message.getSubject()).isEqualTo("Avis Stades, Les Nomades du Ballon : votre avis a été supprimé");
		assertThat(message.getText()).isEqualTo(
				"""
						Bonjour Marc,

						Le 26 décembre 2026 à 10 h 15, un administrateur de l'association a supprimé votre avis sur ce stade : San Siro (visite du 9 novembre 2026).

						Motif : propos injurieux. Il enfreint nos conditions d'utilisation, partie « Avis publiés » : https://example.org/avis-stades/conditions-utilisation
						Explication de l'association : Insulte le personnel.

						Cette décision a été prise par une personne, sans outil automatique. Votre avis et ses photos sont effacés et ne comptent plus dans les moyennes. Cette suppression est définitive.

						L'association ne garde pas cette explication : conservez ce message. Si vous n'êtes pas d'accord, écrivez au bureau de l'association. Vous pouvez aussi saisir la justice.

						Les Nomades du Ballon
						""");
	}

	@Test
	void tellsTheAuthorThatADeletionFollowsAReport() {
		emails.tellTheAuthor(removed(true));

		assertThat(sent(1).getFirst().getText())
			.contains("Cette décision a été prise par une personne, à la suite d'un signalement, sans outil automatique.");
	}

	@Test
	void tellsEachReporterThatTheReviewIsDeleted(CapturedOutput output) {
		doThrow(new MailSendException("Refused julien@example.org")).when(mailSender)
			.send(argThat((SimpleMailMessage message) -> message != null
					&& "julien@example.org".equals(message.getTo()[0])));

		assertThatNoException().isThrownBy(() -> emails
			.tellTheReporters(new ReportedReviewRemoved(DECISION, STADIUM, List.of(JULIEN, LEA, UUID.randomUUID()))));

		assertThat(sent(2).getLast().getText()).contains("Bonjour Lea").contains("a décidé de le supprimer.")
			.doesNotContain("Insulte");
		assertThat(output.getAll()).contains(DECISION.toString()).doesNotContain("julien@example.org");
	}

	@Test
	void keepsTheExplanationOutOfTheLogs() {
		assertThat(removed(true)).hasToString(
				"ReviewRemoved[decisionId=" + DECISION + "]");
	}

	private static ReviewRemoved removed(boolean reported) {
		return new ReviewRemoved(DECISION, AUTHOR, STADIUM, LocalDate.of(2026, 11, 9), ReportReason.OFFENSIVE,
				"Insulte le personnel.", Instant.parse("2026-12-26T09:15:00Z"), reported);
	}

	private void decided(DecisionOutcome outcome, ReportReason ground, String statement, UUID... reporters) {
		when(notices.of(DECISION)).thenReturn(Optional.of(new Notice(AUTHOR, STADIUM, LocalDate.of(2026, 11, 9),
				outcome, ground, statement, Instant.parse("2026-12-26T09:15:00Z"), List.of(reporters))));
	}

	private List<SimpleMailMessage> sent(int count) {
		ArgumentCaptor<SimpleMailMessage> messages = ArgumentCaptor.captor();
		verify(mailSender, times(count)).send(messages.capture());
		return messages.getAllValues();
	}

}
