package fr.nomadesduballon.avisstades.moderation;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

import fr.nomadesduballon.avisstades.reviews.ReviewPage;
import fr.nomadesduballon.avisstades.stadiums.StadiumDirectory.StadiumLabel;

/**
 * What moderators read. Nothing here ever tells who reported a review.
 */
final class ModerationViews {

	private ModerationViews() {
	}

	/**
	 * Part of the reviews waiting for a decision, from the oldest report.
	 *
	 * @param total number of waiting reviews
	 * @param hasMore whether another page follows
	 */
	record Queue(int total, boolean hasMore, List<ReportedReview> reviews) {
	}

	/**
	 * Review waiting for a decision.
	 *
	 * @param excerpt start of its comment, or null without any
	 * @param reasons why it is reported, from the most frequent reason
	 */
	record ReportedReview(UUID id, String stadium, String excerpt, Instant firstReportedAt, List<ReasonCount> reasons) {
	}

	record ReasonCount(ReportReason reason, int count) {
	}

	/**
	 * Everything a moderator needs to decide about a review.
	 *
	 * @param own whether the moderator wrote it, and so cannot decide
	 * @param pendingReports number of open reports, to be sent back with the decision
	 * @param decisions earlier decisions about it, from the latest
	 */
	record ReviewFile(FileContent review, String stadium, boolean own, int pendingReports, List<ReasonDetails> reasons,
			List<DecisionView> decisions) {
	}

	/**
	 * Review that an administrator may delete, reported or not.
	 *
	 * @param own whether the administrator wrote it, and so deletes it as an author
	 * @param pendingReports number of open reports
	 */
	record AdminReview(FileContent review, StadiumLabel stadium, boolean own, int pendingReports) {
	}

	record FileContent(@JsonUnwrapped ReviewPage.Review content, boolean hidden) {
	}

	/**
	 * Open reports that give the same reason.
	 *
	 * @param details what the members wrote, from the oldest, those who wrote nothing left out
	 */
	record ReasonDetails(ReportReason reason, int count, List<String> details) {
	}

	/**
	 * Part of the decisions, from the latest.
	 */
	record Journal(boolean hasMore, List<DecisionView> decisions) {
	}

	/**
	 * Decision taken in the past.
	 *
	 * @param reviewId identifier of the review, or null once it is erased
	 * @param statement explanation, or null when none was given or once the review is erased
	 * @param moderator pseudo of the moderator, or null when the account no longer exists
	 * @param erased whether the review was erased with the account of its author
	 */
	record DecisionView(UUID id, UUID reviewId, String stadium, DecisionOutcome outcome, ReportReason ground,
			String statement, String moderator, boolean erased, Instant decidedAt) {
	}

}
