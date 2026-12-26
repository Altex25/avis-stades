package fr.nomadesduballon.avisstades.moderation;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * An administrator has deleted a review. The event carries what its author is told, because nothing else keeps it.
 *
 * @param decisionId line of the journal
 * @param authorId account that wrote the review
 * @param statement explanation of the administrator, for the author only
 * @param reported whether someone had reported the review
 */
public record ReviewRemoved(UUID decisionId, UUID authorId, UUID stadiumId, LocalDate visitedOn, ReportReason ground,
		String statement, Instant removedAt, boolean reported) {

	/** Leaves out the explanation and the author, so that they never end up in a log. */
	@Override
	public String toString() {
		return "ReviewRemoved[decisionId=" + decisionId + "]";
	}

}
