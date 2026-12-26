package fr.nomadesduballon.avisstades.moderation;

/**
 * Deletion as an administrator sends it, before any check.
 *
 * @param ground rule that the review breaks
 * @param statement explanation for its author
 */
record RemovalSubmission(ReportReason ground, String statement) {
}
