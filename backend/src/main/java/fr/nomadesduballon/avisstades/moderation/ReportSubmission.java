package fr.nomadesduballon.avisstades.moderation;

/**
 * Report as it is received, before any check: everything may be missing.
 *
 * @param reason why the review is reported
 * @param details plain text for the moderators only
 */
record ReportSubmission(ReportReason reason, String details) {
}
