package fr.nomadesduballon.avisstades.reviews;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fr.nomadesduballon.avisstades.RequestRateLimiter;
import fr.nomadesduballon.avisstades.stadiums.StadiumDirectory;

/**
 * Publishes a review as soon as it is received. A review sent again with the same identifier, because its answer was
 * lost, is not saved twice: the author gets the one already saved. Logs give identifiers only.
 */
@Service
class ReviewPublishing {

	private static final Logger LOGGER = LoggerFactory.getLogger(ReviewPublishing.class);

	private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

	private static final int REVIEWS_PER_ACCOUNT_PER_HOUR = 10;

	private final StadiumDirectory stadiums;

	private final NewReviews newReviews;

	private final PublishedReviews publishedReviews;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final RequestRateLimiter limiter;

	ReviewPublishing(StadiumDirectory stadiums, NewReviews newReviews, PublishedReviews publishedReviews,
			ApplicationEventPublisher events, Clock clock) {
		this.stadiums = stadiums;
		this.newReviews = newReviews;
		this.publishedReviews = publishedReviews;
		this.events = events;
		this.clock = clock;
		this.limiter = new RequestRateLimiter(clock, Duration.ofHours(1), REVIEWS_PER_ACCOUNT_PER_HOUR);
	}

	/**
	 * Checks and saves a review, then announces it once the transaction is committed.
	 * @param author account that signs the review
	 */
	@Transactional
	Publication publish(UUID author, UUID stadium, ReviewSubmission submission) {
		NewReview review = NewReview.from(submission, LocalDate.ofInstant(clock.instant(), PARIS));
		if (!stadiums.exists(stadium)) {
			throw new UnknownStadiumException();
		}
		Optional<Publication> repeated = alreadyPublished(author, review.id());
		if (repeated.isPresent()) {
			return repeated.get();
		}
		if (!limiter.tryAcquire(author.toString())) {
			LOGGER.warn("Review refused for account {}: too many within an hour", author);
			throw new TooManyReviewsException();
		}
		if (!newReviews.insert(author, stadium, clock.instant().truncatedTo(ChronoUnit.MICROS), review)) {
			return alreadyPublished(author, review.id()).orElseThrow(VisitAlreadyReviewedException::new);
		}
		events.publishEvent(new ReviewPublished(review.id(), stadium));
		LOGGER.info("Review {} of stadium {} published by account {}", review.id(), stadium, author);
		return new Publication(publishedReviews.find(review.id()), true);
	}

	private Optional<Publication> alreadyPublished(UUID author, UUID reviewId) {
		return newReviews.authorOf(reviewId).map(existing -> {
			if (!existing.equals(author)) {
				LOGGER.warn("Review refused for account {}: identifier of another author", author);
				throw new ReviewIdentifierConflictException();
			}
			return new Publication(publishedReviews.find(reviewId), false);
		});
	}

	/**
	 * Outcome of a submission.
	 *
	 * @param review the review as anyone can read it
	 * @param created whether this submission saved it, rather than an earlier one
	 */
	record Publication(ReviewPage.Review review, boolean created) {
	}

}
