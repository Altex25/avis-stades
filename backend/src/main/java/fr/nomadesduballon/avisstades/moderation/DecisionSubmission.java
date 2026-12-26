package fr.nomadesduballon.avisstades.moderation;

import java.util.UUID;

/**
 * Decision as it is received, before any check: everything may be missing.
 *
 * @param outcome what is decided
 * @param ground rule that a hidden review breaks
 * @param statement explanation, sent to the author when the review is hidden or restored
 * @param pendingReports number of open reports that the moderator was shown
 * @param lastDecision latest decision about the review that the moderator was shown, none when there was none
 */
record DecisionSubmission(DecisionOutcome outcome, ReportReason ground, String statement, Integer pendingReports,
		UUID lastDecision) {
}
