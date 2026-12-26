package fr.nomadesduballon.avisstades.reviews;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import fr.nomadesduballon.avisstades.users.AccountDeleted;
import fr.nomadesduballon.avisstades.users.AccountPseudos;

/**
 * Erases the reviews of deleted accounts, with their ratings, costs, photos and departure city: as soon as the deletion is
 * announced, and at startup and each night for the reviews left without account, because an event whose handling
 * failed is not sent again.
 */
@Component
class ReviewErasure {

	private static final Logger LOGGER = LoggerFactory.getLogger(ReviewErasure.class);

	private final JdbcClient jdbc;

	private final AccountPseudos accounts;

	private final ReviewPhotos photos;

	private final ApplicationEventPublisher events;

	private final TransactionTemplate transaction;

	ReviewErasure(JdbcClient jdbc, AccountPseudos accounts, ReviewPhotos photos, ApplicationEventPublisher events,
			PlatformTransactionManager transactionManager) {
		this.jdbc = jdbc;
		this.accounts = accounts;
		this.photos = photos;
		this.events = events;
		this.transaction = new TransactionTemplate(transactionManager);
	}

	@ApplicationModuleListener
	void on(AccountDeleted event) {
		eraseReviewsOf(event.accountId());
	}

	/**
	 * Catches up before the application reports that it is ready. A failure is logged and does not stop it.
	 */
	@EventListener(ApplicationReadyEvent.class)
	void catchUpAtStartup() {
		eraseOrphans();
	}

	@Scheduled(cron = "${app.reviews.cleanup-cron:0 30 3 * * *}")
	void catchUpEachNight() {
		eraseOrphans();
	}

	/**
	 * Erases every review of an account, hidden ones included, and announces each of them.
	 */
	void eraseReviewsOf(UUID author) {
		transaction.executeWithoutResult(status -> {
			photos.discardThoseOf(author);
			List<ReviewDeleted> erased = jdbc.sql("DELETE FROM review WHERE author_id = :author RETURNING id, stadium_id")
				.param("author", author)
				.query((line, index) -> new ReviewDeleted(line.getObject("id", UUID.class),
						line.getObject("stadium_id", UUID.class)))
				.list();
			erased.forEach(events::publishEvent);
			if (!erased.isEmpty()) {
				LOGGER.info("{} reviews of the deleted account {} erased", erased.size(), author);
			}
		});
	}

	/**
	 * Erases the reviews whose author no longer has an account. Authors are read before accounts: the other way round,
	 * the review of a brand new account would look like an orphan. A failure is logged and does not stop the others.
	 */
	void eraseOrphans() {
		try {
			Set<UUID> orphans = new HashSet<>(
					jdbc.sql("SELECT DISTINCT author_id FROM review").query(UUID.class).list());
			orphans.removeAll(accounts.of(orphans).keySet());
			for (UUID author : orphans) {
				try {
					eraseReviewsOf(author);
				}
				catch (RuntimeException ex) {
					LOGGER.error("Reviews of the deleted account {} could not be erased", author, ex);
				}
			}
		}
		catch (RuntimeException ex) {
			LOGGER.error("Reviews of deleted accounts could not be searched", ex);
		}
	}

}
