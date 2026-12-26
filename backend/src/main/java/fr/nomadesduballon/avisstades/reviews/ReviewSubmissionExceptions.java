package fr.nomadesduballon.avisstades.reviews;

/**
 * Raised when a review is about a stadium that the catalogue does not have.
 */
class UnknownStadiumException extends RuntimeException {
}

/**
 * Raised when a stadium has no published review with this identifier.
 */
class UnknownReviewException extends RuntimeException {
}

/**
 * Raised when the identifier of a new review is already the one of another author's review.
 */
class ReviewIdentifierConflictException extends RuntimeException {
}

/**
 * Raised when the author has already reviewed this stadium for the same day.
 */
class VisitAlreadyReviewedException extends RuntimeException {
}

/**
 * Raised when an account publishes too many reviews within an hour.
 */
class TooManyReviewsException extends RuntimeException {
}

/**
 * Too many submissions with photos are being handled at this moment.
 */
class TooManyUploadsException extends RuntimeException {

}
