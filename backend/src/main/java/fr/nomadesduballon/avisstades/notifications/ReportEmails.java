package fr.nomadesduballon.avisstades.notifications;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import fr.nomadesduballon.avisstades.moderation.ReportReason;
import fr.nomadesduballon.avisstades.moderation.ReviewReported;
import fr.nomadesduballon.avisstades.stadiums.StadiumDirectory;
import fr.nomadesduballon.avisstades.users.AccountContacts;

/**
 * Acknowledges the reports of members, as article 16 of the Digital Services Act asks. The e-mail quotes neither the
 * review nor the details given. It is left out when many e-mails were already sent that day, so that a flood of
 * reports cannot keep registrations from being confirmed; the report itself is saved in any case.
 */
@Component
class ReportEmails {

	private static final DateTimeFormatter REPORT_DATE = DateTimeFormatter
		.ofPattern("d MMMM yyyy 'à' HH 'h' mm", Locale.FRENCH)
		.withZone(ZoneId.of("Europe/Paris"));

	private final Mailer mailer;

	private final AccountContacts contacts;

	private final StadiumDirectory stadiums;

	ReportEmails(Mailer mailer, AccountContacts contacts, StadiumDirectory stadiums) {
		this.mailer = mailer;
		this.contacts = contacts;
		this.stadiums = stadiums;
	}

	@ApplicationModuleListener
	void on(ReviewReported event) {
		contacts.of(event.reporterId())
			.ifPresent(reporter -> mailer.sendIfHalfOfTheCeilingIsFree(reporter.email(),
					"Avis Stades, Les Nomades du Ballon : signalement bien reçu", """
							Bonjour %s,

							Le %s, vous avez signalé un avis sur ce stade : %s. Motif : %s.

							La modération va l'examiner. L'avis reste visible jusqu'à sa décision. Son auteur ne saura pas que le signalement vient de vous.

							Si vous n'êtes pas à l'origine de ce signalement, prévenez le bureau de l'association.

							Les Nomades du Ballon
							"""
						.formatted(reporter.pseudo(), REPORT_DATE.format(event.reportedAt()),
								stadiums.nameOf(event.stadiumId()).orElse("inconnu"), reasonName(event.reason()))));
	}

	private static String reasonName(ReportReason reason) {
		return switch (reason) {
			case FAKE -> "faux avis";
			case OFFENSIVE -> "propos injurieux";
			case OFF_TOPIC -> "hors sujet";
			case PERSONAL_DATA -> "données personnelles";
			case OTHER -> "autre";
		};
	}

}
