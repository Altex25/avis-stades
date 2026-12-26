package fr.nomadesduballon.avisstades.reviews;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import fr.nomadesduballon.avisstades.RequestRateLimiter;
import fr.nomadesduballon.avisstades.photos.InvalidPhotoException;
import fr.nomadesduballon.avisstades.photos.PhotoStore;
import fr.nomadesduballon.avisstades.photos.PhotoStore.StoredPhoto;
import fr.nomadesduballon.avisstades.photos.PhotosUnavailableException;
import fr.nomadesduballon.avisstades.reviews.InvalidReviewException.FieldError;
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

	private final ReviewPhotos photos;

	private final PhotoStore store;

	private final ApplicationEventPublisher events;

	private final TransactionTemplate transaction;

	private final TransactionTemplate reading;

	private final Clock clock;

	private final RequestRateLimiter limiter;

	ReviewPublishing(StadiumDirectory stadiums, NewReviews newReviews, PublishedReviews publishedReviews,
			ReviewPhotos photos, PhotoStore store, ApplicationEventPublisher events,
			PlatformTransactionManager transactions, Clock clock) {
		this.stadiums = stadiums;
		this.newReviews = newReviews;
		this.publishedReviews = publishedReviews;
		this.photos = photos;
		this.store = store;
		this.transaction = new TransactionTemplate(transactions);
		this.reading = new TransactionTemplate(transactions);
		this.reading.setReadOnly(true);
		this.reading.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
		this.events = events;
		this.clock = clock;
		this.limiter = new RequestRateLimiter(clock, Duration.ofHours(1), REVIEWS_PER_ACCOUNT_PER_HOUR);
	}

	/**
	 * Checks and saves a review with its photos, then announces it once the transaction is committed. Photos are
	 * converted and stored before the transaction, which would otherwise hold a connection for seconds. They are
	 * discarded when the review is refused; when the outcome of the transaction is unknown, the nightly cleanup decides.
	 * @param author account that signs the review
	 * @param files photos as JPEG, in the order of the submission
	 */
	Publication publish(UUID author, UUID stadium, ReviewSubmission submission, List<byte[]> files) {
		NewReview review = NewReview.from(submission, LocalDate.ofInstant(clock.instant(), PARIS));
		if (review.photos().size() != files.size()) {
			throw new InvalidReviewException(List.of(new FieldError("photos", "mismatch")));
		}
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
		List<StoredPhoto> stored = store(files);
		Publication published = transaction.execute(status -> save(author, stadium, review, stored));
		if (published == null) {
			store.discard(keysOf(stored));
			return alreadyPublished(author, review.id()).orElseThrow(VisitAlreadyReviewedException::new);
		}
		LOGGER.info("Review {} of stadium {} published by account {} with {} photos", review.id(), stadium, author,
				stored.size());
		return published;
	}

	private List<StoredPhoto> store(List<byte[]> files) {
		List<StoredPhoto> stored = new ArrayList<>();
		try {
			for (byte[] file : files) {
				stored.add(store.store(file));
			}
			return stored;
		}
		catch (InvalidPhotoException ex) {
			store.discard(keysOf(stored));
			throw new InvalidReviewException(List.of(new FieldError("photos." + stored.size(), ex.code())));
		}
		catch (PhotosUnavailableException ex) {
			store.discard(keysOf(stored));
			LOGGER.error("Photos cannot be stored", ex);
			throw ex;
		}
	}

	private static List<UUID> keysOf(List<StoredPhoto> photos) {
		return photos.stream().map(StoredPhoto::key).toList();
	}

	private Publication save(UUID author, UUID stadium, NewReview review, List<StoredPhoto> stored) {
		if (!newReviews.insert(author, stadium, clock.instant().truncatedTo(ChronoUnit.MICROS), review)) {
			return null;
		}
		photos.insert(review.id(), stored, review.photos());
		events.publishEvent(new ReviewPublished(review.id(), stadium));
		return new Publication(publishedReviews.find(review.id()), true);
	}

	private Optional<Publication> alreadyPublished(UUID author, UUID reviewId) {
		return reading.execute(status -> newReviews.authorOf(reviewId).map(existing -> {
			if (!existing.equals(author)) {
				LOGGER.warn("Review refused for account {}: identifier of another author", author);
				throw new ReviewIdentifierConflictException();
			}
			return new Publication(publishedReviews.find(reviewId), false);
		}));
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
