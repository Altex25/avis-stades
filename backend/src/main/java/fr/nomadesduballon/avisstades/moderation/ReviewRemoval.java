package fr.nomadesduballon.avisstades.moderation;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import fr.nomadesduballon.avisstades.moderation.ModerationViews.AdminReview;
import fr.nomadesduballon.avisstades.moderation.ModerationViews.FileContent;
import fr.nomadesduballon.avisstades.moderation.ModerationViews.ReasonDetails;
import fr.nomadesduballon.avisstades.reviews.ReviewModeration;
import fr.nomadesduballon.avisstades.reviews.ReviewModeration.ModeratedReview;
import fr.nomadesduballon.avisstades.stadiums.StadiumDirectory;

/**
 * Deletes for good any review that an administrator chooses, reported or not. The journal keeps who, when and on which
 * ground; the explanation only goes to the author. Administrators delete their own reviews like any author.
 */
@Service
class ReviewRemoval {

	private static final Logger LOGGER = LoggerFactory.getLogger(ReviewRemoval.class);

	private final ReviewModeration reviews;

	private final Reports reports;

	private final Decisions decisions;

	private final StadiumDirectory stadiums;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	ReviewRemoval(ReviewModeration reviews, Reports reports, Decisions decisions, StadiumDirectory stadiums,
			ApplicationEventPublisher events, Clock clock) {
		this.reviews = reviews;
		this.reports = reports;
		this.decisions = decisions;
		this.stadiums = stadiums;
		this.events = events;
		this.clock = clock;
	}

	/**
	 * Shows a review before it is deleted.
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	AdminReview read(UUID administrator, UUID reviewId) {
		ModeratedReview review = find(reviewId);
		return new AdminReview(new FileContent(review.content(), review.hidden()),
				stadiums.labels(List.of(review.stadiumId())).get(review.stadiumId()),
				review.authorId().equals(administrator), pendingReports(reviewId));
	}

	URI photo(UUID reviewId, UUID photoId) {
		return reviews.photo(reviewId, photoId).orElseThrow(UnknownReportedReviewException::new);
	}

	/**
	 * Checks the reasons, writes the journal and erases the review, then announces it once the transaction is
	 * committed. A hidden review counts as reported: moderators only hide those that are.
	 */
	@Transactional
	void remove(UUID administrator, UUID reviewId, RemovalSubmission submission) {
		NewDecision decision = NewDecision.deletion(submission.ground(), submission.statement());
		reviews.lock(reviewId);
		ModeratedReview review = find(reviewId);
		if (review.authorId().equals(administrator)) {
			throw new OwnReviewException();
		}
		UUID id = UUID.randomUUID();
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		List<UUID> reporters = reports.openReportersOf(reviewId);
		boolean reported = review.hidden() || pendingReports(reviewId) > 0;
		decisions.insert(id, review, administrator, decision, now);
		reviews.erase(reviewId);
		events.publishEvent(new ReviewRemoved(id, review.authorId(), review.stadiumId(), review.content().visitedOn(),
				decision.ground(), decision.statement(), now, reported));
		if (!reporters.isEmpty()) {
			events.publishEvent(new ReportedReviewRemoved(id, review.stadiumId(), reporters));
		}
		LOGGER.info("Decision {} about review {}: {}", id, reviewId, decision.outcome());
	}

	private int pendingReports(UUID reviewId) {
		return reports.openDetails(reviewId).stream().mapToInt(ReasonDetails::count).sum();
	}

	private ModeratedReview find(UUID reviewId) {
		return reviews.find(List.of(reviewId)).stream().findFirst().orElseThrow(UnknownReportedReviewException::new);
	}

}
