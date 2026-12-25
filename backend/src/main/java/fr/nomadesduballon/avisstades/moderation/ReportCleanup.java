package fr.nomadesduballon.avisstades.moderation;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import fr.nomadesduballon.avisstades.reviews.ReviewDeleted;
import fr.nomadesduballon.avisstades.reviews.ReviewDirectory;
import fr.nomadesduballon.avisstades.users.AccountDeleted;
import fr.nomadesduballon.avisstades.users.AccountPseudos;

/**
 * Keeps the reports and decisions of a deleted account without any link to it, and erases what is about an erased
 * review, its reports and the statements of its decisions: as soon as it is announced, and at startup and each night
 * for what was missed, because an event whose handling failed is not sent again.
 */
@Component
class ReportCleanup {

	private static final Logger LOGGER = LoggerFactory.getLogger(ReportCleanup.class);

	private final Reports reports;

	private final Decisions decisions;

	private final AccountPseudos accounts;

	private final ReviewDirectory reviews;

	ReportCleanup(Reports reports, Decisions decisions, AccountPseudos accounts, ReviewDirectory reviews) {
		this.reports = reports;
		this.decisions = decisions;
		this.accounts = accounts;
		this.reviews = reviews;
	}

	@ApplicationModuleListener
	void on(AccountDeleted event) {
		forget(event.accountId());
	}

	@ApplicationModuleListener
	void on(ReviewDeleted event) {
		eraseAbout(event.reviewId());
	}

	/**
	 * Catches up before the application reports that it is ready. A failure is logged and does not stop it.
	 */
	@EventListener(ApplicationReadyEvent.class)
	void catchUpAtStartup() {
		catchUp();
	}

	@Scheduled(cron = "${app.moderation.cleanup-cron:0 45 3 * * *}")
	void catchUpEachNight() {
		catchUp();
	}

	void forget(UUID account) {
		reports.forgetReporter(account);
		decisions.forgetModerator(account);
	}

	private void eraseAbout(UUID review) {
		reports.eraseAbout(review);
		decisions.eraseStatementsAbout(review);
	}

	/**
	 * Reports are read before accounts and reviews: the other way round, a report on a brand new review, or by a
	 * brand new account, would look like an orphan. A failure is logged, changes nothing and stops nothing else.
	 */
	private void catchUp() {
		UnaryOperator<Set<UUID>> existingAccounts = known -> accounts.of(known).keySet();
		handleMissing("reporters", reports::reporters, existingAccounts, reports::forgetReporter);
		handleMissing("moderators", decisions::moderators, existingAccounts, decisions::forgetModerator);
		handleMissing("reviews", reports::reviews, reviews::existing, this::eraseAbout);
		handleMissing("decided reviews", decisions::reviews, reviews::existing, this::eraseAbout);
	}

	private static void handleMissing(String what, Supplier<List<UUID>> reported,
			UnaryOperator<Set<UUID>> existing, Consumer<UUID> action) {
		try {
			Set<UUID> known = Set.copyOf(reported.get());
			Set<UUID> missing = new HashSet<>(known);
			missing.removeAll(existing.apply(known));
			for (UUID id : missing) {
				try {
					action.accept(id);
				}
				catch (RuntimeException ex) {
					LOGGER.error("What is about {} could not be cleaned up", id, ex);
				}
			}
		}
		catch (RuntimeException ex) {
			LOGGER.error("Missing {} could not be searched", what, ex);
		}
	}

}
