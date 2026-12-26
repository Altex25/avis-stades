package fr.nomadesduballon.avisstades.moderation;

import java.util.List;
import java.util.UUID;

/**
 * An administrator has deleted a review while members were waiting for an answer to their report. Kept apart from
 * {@link ReviewRemoved}, so that those who reported are never stored next to the author or the explanation.
 *
 * @param decisionId line of the journal
 * @param reporters members to tell
 */
public record ReportedReviewRemoved(UUID decisionId, UUID stadiumId, List<UUID> reporters) {

	/** Leaves out the accounts, so that they never end up in a log. */
	@Override
	public String toString() {
		return "ReportedReviewRemoved[decisionId=" + decisionId + "]";
	}

}
