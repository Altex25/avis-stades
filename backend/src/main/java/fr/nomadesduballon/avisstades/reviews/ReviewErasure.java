package fr.nomadesduballon.avisstades.reviews;

import java.util.Collection;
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
 * Erases reviews with their ratings, costs, photos and departure city: the one that its author or an administrator
 * deletes, and those of deleted accounts, as soon as the deletion is announced, and at startup and each night for the
 * reviews left without account, because an event whose handling failed is not sent again.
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
			List<UUID> reviews = jdbc.sql("SELECT id FROM review WHERE author_id = :author FOR UPDATE")
				.param("author", author)
				.query(UUID.class)
				.list();
			if (!reviews.isEmpty()) {
				erase(reviews);
				LOGGER.info("{} reviews of the deleted account {} erased", reviews.size(), author);
			}
		});
	}

	/**
	 * Erases a review, hidden or not, if this account wrote it, and announces it.
	 * @return whether there was such a review
	 */
	boolean eraseOwn(UUID author, UUID review) {
		boolean own = Boolean.TRUE.equals(transaction.execute(status -> {
			List<UUID> found = jdbc.sql("SELECT id FROM review WHERE id = :id AND author_id = :author FOR UPDATE")
				.param("id", review)
				.param("author", author)
				.query(UUID.class)
				.list();
			if (!found.isEmpty()) {
				erase(found);
			}
			return !found.isEmpty();
		}));
		if (own) {
			LOGGER.info("Review {} deleted by its author {}", review, author);
		}
		return own;
	}

	/**
	 * Erases these reviews and announces each of them, within the transaction of the caller.
	 */
	void erase(Collection<UUID> reviews) {
		photos.discardThoseOf(reviews);
		jdbc.sql("DELETE FROM review WHERE id IN (:ids) RETURNING id, stadium_id")
			.param("ids", reviews)
			.query((line, index) -> new ReviewDeleted(line.getObject("id", UUID.class),
					line.getObject("stadium_id", UUID.class)))
			.list()
			.forEach(events::publishEvent);
	}

	/**
	 * Erases the reviews whose author no longer has an account. Authors are read before accounts: the other way round,
	 * the review of a brand new account would look like an orphan. When none of the authors has an account, the accounts
	 * are more likely to be missing from a badly restored database, and nothing is erased. A failure is logged and does
	 * not stop the others.
	 */
	void eraseOrphans() {
		try {
			Set<UUID> orphans = new HashSet<>(
					jdbc.sql("SELECT DISTINCT author_id FROM review").query(UUID.class).list());
			Set<UUID> known = accounts.of(orphans).keySet();
			if (known.isEmpty() && !orphans.isEmpty()) {
				LOGGER.error("None of the {} authors of reviews has an account: nothing is erased", orphans.size());
				return;
			}
			orphans.removeAll(known);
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
