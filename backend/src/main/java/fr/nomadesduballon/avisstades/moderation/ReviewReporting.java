package fr.nomadesduballon.avisstades.moderation;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fr.nomadesduballon.avisstades.RequestRateLimiter;
import fr.nomadesduballon.avisstades.reviews.ReviewDirectory;
import fr.nomadesduballon.avisstades.reviews.ReviewDirectory.PublishedReview;

/**
 * Receives the reports of members on published reviews: one per review and per account, never on one's own review.
 * The review stays visible until a moderator decides. Logs name the report rather than the account, so that they do
 * not lead back to a member whose account is deleted.
 */
@Service
class ReviewReporting {

	private static final Logger LOGGER = LoggerFactory.getLogger(ReviewReporting.class);

	private static final int REPORTS_PER_ACCOUNT_PER_HOUR = 10;

	private final ReviewDirectory reviews;

	private final Reports reports;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final RequestRateLimiter limiter;

	ReviewReporting(ReviewDirectory reviews, Reports reports, ApplicationEventPublisher events, Clock clock) {
		this.reviews = reviews;
		this.reports = reports;
		this.events = events;
		this.clock = clock;
		this.limiter = new RequestRateLimiter(clock, Duration.ofHours(1), REPORTS_PER_ACCOUNT_PER_HOUR);
	}

	/**
	 * Checks and saves a report, then announces it once the transaction is committed.
	 * @param reporter account that reports the review
	 */
	@Transactional
	void report(UUID reporter, UUID reviewId, ReportSubmission submission) {
		NewReport report = NewReport.from(submission);
		PublishedReview review = reviews.holdPublished(reviewId).orElseThrow(ReviewNotPublishedException::new);
		if (review.authorId().equals(reporter)) {
			throw new OwnReviewException();
		}
		if (!limiter.tryAcquire(reporter.toString())) {
			LOGGER.warn("Report refused for account {}: too many within an hour", reporter);
			throw new TooManyReportsException();
		}
		UUID id = UUID.randomUUID();
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		if (!reports.insert(id, reviewId, reporter, report, now)) {
			throw new AlreadyReportedException();
		}
		events.publishEvent(new ReviewReported(reporter, review.stadiumId(), report.reason(), now));
		LOGGER.info("Review {} reported, report {}: {}", reviewId, id, report.reason());
	}

}
