package fr.nomadesduballon.avisstades.reviews;

import java.util.List;

/**
 * A review breaks one or more rules; every invalid field is listed.
 */
class InvalidReviewException extends RuntimeException {

	private final transient List<FieldError> errors;

	InvalidReviewException(List<FieldError> errors) {
		super("Invalid review");
		this.errors = List.copyOf(errors);
	}

	List<FieldError> errors() {
		return errors;
	}

	/**
	 * Invalid field of a review.
	 *
	 * @param field name of the field, such as {@code visitedOn} or {@code costs.FOOD}
	 * @param code reason: {@code required}, {@code invalid}, {@code future}, {@code too-old}, {@code negative},
	 * {@code too-high}, {@code too-long} or {@code already-reviewed}
	 */
	record FieldError(String field, String code) {
	}

}
