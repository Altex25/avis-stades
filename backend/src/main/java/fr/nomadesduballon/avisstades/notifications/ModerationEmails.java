package fr.nomadesduballon.avisstades.notifications;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import fr.nomadesduballon.avisstades.moderation.DecisionNotices;
import fr.nomadesduballon.avisstades.moderation.DecisionNotices.Notice;
import fr.nomadesduballon.avisstades.moderation.DecisionOutcome;
import fr.nomadesduballon.avisstades.moderation.ReportedReviewRemoved;
import fr.nomadesduballon.avisstades.moderation.ReviewModerated;
import fr.nomadesduballon.avisstades.moderation.ReviewRemoved;
import fr.nomadesduballon.avisstades.stadiums.StadiumDirectory;
import fr.nomadesduballon.avisstades.users.AccountContacts;
import fr.nomadesduballon.avisstades.users.AccountContacts.Contact;

/**
 * Announces the decisions of the team. The author of a hidden or deleted review gets the statement of reasons that
 * article 17 of the Digital Services Act asks for, whatever the daily ceiling; the members who reported the review are
 * told the outcome, as article 16 asks, but neither the statement nor the author. Authors and reporters are told
 * separately, so that a failure on one side does not deprive the other.
 */
@Component
class ModerationEmails {

	private static final Logger LOG = LoggerFactory.getLogger(ModerationEmails.class);

	private static final String SUBJECT = "Avis Stades, Les Nomades du Ballon : ";

	private static final DateTimeFormatter DECISION_DATE = DateTimeFormatter
		.ofPattern("d MMMM yyyy 'à' HH 'h' mm", Locale.FRENCH)
		.withZone(ZoneId.of("Europe/Paris"));

	private static final DateTimeFormatter VISIT_DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);

	private final Mailer mailer;

	private final DecisionNotices notices;

	private final AccountContacts contacts;

	private final StadiumDirectory stadiums;

	private final String baseUrl;

	ModerationEmails(Mailer mailer, DecisionNotices notices, AccountContacts contacts, StadiumDirectory stadiums,
			@Value("${app.base-url}") String baseUrl) {
		this.mailer = mailer;
		this.notices = notices;
		this.contacts = contacts;
		this.stadiums = stadiums;
		this.baseUrl = baseUrl;
	}

	@Async
	@TransactionalEventListener
	void tellTheAuthor(ReviewModerated event) {
		notices.of(event.decisionId())
			.filter(notice -> notice.outcome() != DecisionOutcome.KEPT)
			.ifPresent(notice -> contacts.of(notice.authorId()).ifPresent(author -> {
				if (notice.outcome() == DecisionOutcome.HIDDEN) {
					mailer.sendRegardlessOfCeiling(author.email(), SUBJECT + "votre avis a été masqué",
							hidden(author, notice));
				}
				else {
					mailer.sendRegardlessOfCeiling(author.email(), SUBJECT + "votre avis est de nouveau en ligne",
							restored(author, notice));
				}
			}));
	}

	@Async
	@TransactionalEventListener
	void tellTheReporters(ReviewModerated event) {
		notices.of(event.decisionId())
			.ifPresent(notice -> notice.reporters()
				.forEach(reporter -> contacts.of(reporter)
					.ifPresent(contact -> tellTheReporter(event.decisionId(), contact, notice.stadiumId(),
							notice.outcome() == DecisionOutcome.HIDDEN ? "masquer" : "laisser en ligne"))));
	}

	@Async
	@TransactionalEventListener
	void tellTheAuthor(ReviewRemoved event) {
		contacts.of(event.authorId())
			.ifPresent(author -> mailer.sendRegardlessOfCeiling(author.email(), SUBJECT + "votre avis a été supprimé",
					deleted(author, event)));
	}

	@Async
	@TransactionalEventListener
	void tellTheReporters(ReportedReviewRemoved event) {
		event.reporters()
			.forEach(reporter -> contacts.of(reporter)
				.ifPresent(contact -> tellTheReporter(event.decisionId(), contact, event.stadiumId(), "supprimer")));
	}

	private void tellTheReporter(UUID decisionId, Contact reporter, UUID stadiumId, String outcome) {
		try {
			mailer.send(reporter.email(), SUBJECT + "votre signalement a été traité", """
					Bonjour %s,

					Vous aviez signalé un avis sur ce stade : %s. La modération l'a examiné et a décidé de le %s.

					Cette décision a été prise par une personne. Si vous n'êtes pas d'accord, écrivez au bureau de l'association.

					Les Nomades du Ballon
					""".formatted(reporter.pseudo(), stadium(stadiumId), outcome));
		}
		catch (EmailNotSentException exception) {
			LOG.warn("A reporter could not be told about decision {}", decisionId);
		}
	}

	private String hidden(Contact author, Notice notice) {
		return """
				Bonjour %s,

				Le %s, la modération a masqué votre avis sur ce stade : %s (visite du %s).

				Motif : %s. Il enfreint nos conditions d'utilisation, partie « Avis publiés » : %s/conditions-utilisation
				Explication de la modération : %s

				Cette décision a été prise par une personne, à la suite d'un signalement, sans outil automatique. Votre avis n'est plus visible et ne compte plus dans les moyennes, sans limite de durée.

				Si vous n'êtes pas d'accord, écrivez au bureau de l'association, qui réexaminera votre avis. Vous pouvez aussi saisir la justice.

				Les Nomades du Ballon
				"""
			.formatted(author.pseudo(), DECISION_DATE.format(notice.decidedAt()), stadium(notice.stadiumId()),
					day(notice.visitedOn()), ReasonNames.of(notice.ground()), baseUrl, notice.statement());
	}

	private String deleted(Contact author, ReviewRemoved event) {
		return """
				Bonjour %s,

				Le %s, un administrateur de l'association a supprimé votre avis sur ce stade : %s (visite du %s).

				Motif : %s. Il enfreint nos conditions d'utilisation, partie « Avis publiés » : %s/conditions-utilisation
				Explication de l'association : %s

				Cette décision a été prise par une personne,%s sans outil automatique. Votre avis et ses photos sont effacés et ne comptent plus dans les moyennes. Cette suppression est définitive.

				L'association ne garde pas cette explication : conservez ce message. Si vous n'êtes pas d'accord, écrivez au bureau de l'association. Vous pouvez aussi saisir la justice.

				Les Nomades du Ballon
				"""
			.formatted(author.pseudo(), DECISION_DATE.format(event.removedAt()), stadium(event.stadiumId()),
					day(event.visitedOn()), ReasonNames.of(event.ground()), baseUrl, event.statement(),
					event.reported() ? " à la suite d'un signalement," : "");
	}

	private String restored(Contact author, Notice notice) {
		return """
				Bonjour %s,

				Le %s, la modération a remis en ligne votre avis sur ce stade : %s (visite du %s).

				Explication de la modération : %s

				Les Nomades du Ballon
				""".formatted(author.pseudo(), DECISION_DATE.format(notice.decidedAt()), stadium(notice.stadiumId()),
				day(notice.visitedOn()), notice.statement());
	}

	private String stadium(UUID stadiumId) {
		return stadiums.nameOf(stadiumId).orElse("inconnu");
	}

	private static String day(LocalDate date) {
		return VISIT_DAY.format(date);
	}

}
