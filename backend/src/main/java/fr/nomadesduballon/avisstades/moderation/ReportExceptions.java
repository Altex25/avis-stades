package fr.nomadesduballon.avisstades.moderation;

/**
 * Raised when the reported review cannot be read by everyone: hidden, erased or unknown.
 */
class ReviewNotPublishedException extends RuntimeException {
}

/**
 * Raised when an account reports its own review.
 */
class OwnReviewException extends RuntimeException {
}

/**
 * Raised when an account has already reported this review.
 */
class AlreadyReportedException extends RuntimeException {
}

/**
 * Raised when an account sends too many reports within an hour.
 */
class TooManyReportsException extends RuntimeException {
}
