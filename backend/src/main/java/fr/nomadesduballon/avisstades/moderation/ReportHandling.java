package fr.nomadesduballon.avisstades.moderation;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fr.nomadesduballon.avisstades.reviews.ReviewModeration;
import fr.nomadesduballon.avisstades.reviews.ReviewModeration.ModeratedReview;

/**
 * Takes the decisions of moderators, one at a time for a review. A decision only counts if nothing has changed since
 * the moderator read the page: the latest decision must be the one shown, and closing the reports must close as many as
 * were shown, since reports can only add up between two decisions. Nobody decides about their own review. Logs give
 * identifiers and the outcome, never the statement.
 */
@Service
class ReportHandling {

	private static final Logger LOGGER = LoggerFactory.getLogger(ReportHandling.class);

	private final ReviewModeration reviews;

	private final Reports reports;

	private final Decisions decisions;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	ReportHandling(ReviewModeration reviews, Reports reports, Decisions decisions, ApplicationEventPublisher events,
			Clock clock) {
		this.reviews = reviews;
		this.reports = reports;
		this.decisions = decisions;
		this.events = events;
		this.clock = clock;
	}

	/**
	 * Checks and applies a decision, writes it in the journal, then announces it once the transaction is committed.
	 * @param moderator account that decides
	 */
	@Transactional
	void decide(UUID moderator, UUID reviewId, DecisionSubmission submission) {
		NewDecision decision = NewDecision.from(submission);
		reviews.lock(reviewId);
		ModeratedReview review = reviews.find(List.of(reviewId))
			.stream()
			.findFirst()
			.orElseThrow(UnknownReportedReviewException::new);
		if (review.authorId().equals(moderator)) {
			throw new OwnReviewException();
		}
		if (!Objects.equals(decisions.lastAbout(reviewId).orElse(null), submission.lastDecision())) {
			throw new OutdatedDecisionException();
		}
		UUID id = UUID.randomUUID();
		decisions.insert(id, review, moderator, decision, clock.instant().truncatedTo(ChronoUnit.MICROS));
		boolean upToDate = switch (decision.outcome()) {
			case KEPT -> !review.hidden() && closeReports(reviewId, id, submission.pendingReports());
			case HIDDEN -> closeReports(reviewId, id, submission.pendingReports()) && reviews.hide(reviewId);
			case RESTORED -> reviews.restore(reviewId);
			case DELETED -> false;
		};
		if (!upToDate) {
			throw new OutdatedDecisionException();
		}
		events.publishEvent(new ReviewModerated(id));
		LOGGER.info("Decision {} about review {}: {}", id, reviewId, decision.outcome());
	}

	private boolean closeReports(UUID reviewId, UUID decisionId, Integer shown) {
		int closed = reports.close(reviewId, decisionId);
		return closed > 0 && shown != null && closed == shown;
	}

}
