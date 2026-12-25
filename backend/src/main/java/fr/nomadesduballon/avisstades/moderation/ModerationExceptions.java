package fr.nomadesduballon.avisstades.moderation;

/**
 * Raised when a review was never reported, or no longer exists.
 */
class UnknownReportedReviewException extends RuntimeException {
}

/**
 * Raised when the reports or the review have changed since the moderator read them.
 */
class OutdatedDecisionException extends RuntimeException {
}
