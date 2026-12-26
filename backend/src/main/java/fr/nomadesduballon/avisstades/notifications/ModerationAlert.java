package fr.nomadesduballon.avisstades.notifications;

import java.time.Clock;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import fr.nomadesduballon.avisstades.moderation.ModerationQueue;
import fr.nomadesduballon.avisstades.moderation.ModerationQueue.Waiting;
import fr.nomadesduballon.avisstades.users.AccountContacts;
import fr.nomadesduballon.avisstades.users.AccountContacts.Contact;

/**
 * Reminds moderators and administrators, every morning, of the reviews that wait for a decision: reports are to be
 * handled within 48 hours. Nothing is sent when nothing waits.
 */
@Component
class ModerationAlert {

	private static final Logger LOG = LoggerFactory.getLogger(ModerationAlert.class);

	private static final Duration LONG = Duration.ofHours(24);

	private final Mailer mailer;

	private final ModerationQueue queue;

	private final AccountContacts contacts;

	private final String baseUrl;

	private final Clock clock;

	ModerationAlert(Mailer mailer, ModerationQueue queue, AccountContacts contacts,
			@Value("${app.base-url}") String baseUrl, Clock clock) {
		this.mailer = mailer;
		this.queue = queue;
		this.contacts = contacts;
		this.baseUrl = baseUrl;
		this.clock = clock;
	}

	@Scheduled(cron = "${app.moderation.alert-cron:0 0 8 * * *}", zone = "Europe/Paris")
	void remindTheTeam() {
		Waiting waiting = queue.waiting(clock.instant().minus(LONG));
		if (waiting.reviews() == 0) {
			return;
		}
		for (Contact member : contacts.team()) {
			try {
				mailer.send(member.email(), "Avis Stades, Les Nomades du Ballon : avis à modérer", """
						Bonjour %s,

						%s

						Espace modération : %s/moderation

						Les Nomades du Ballon
						""".formatted(member.pseudo(), sentence(waiting), baseUrl));
			}
			catch (EmailNotSentException exception) {
				LOG.warn("A member of the team could not be reminded of the reviews to moderate");
			}
		}
	}

	private static String sentence(Waiting waiting) {
		if (waiting.reviews() == 1) {
			return "1 avis attend une décision" + (waiting.older() == 1 ? ", depuis plus de 24 heures." : ".");
		}
		return waiting.reviews() + " avis attendent une décision"
				+ (waiting.older() == 0 ? "." : ", dont " + waiting.older() + " depuis plus de 24 heures.");
	}

}
