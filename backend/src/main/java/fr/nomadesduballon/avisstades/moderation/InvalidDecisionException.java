package fr.nomadesduballon.avisstades.moderation;

import java.util.List;

/**
 * A decision breaks one or more rules; every invalid field is listed.
 */
class InvalidDecisionException extends RuntimeException {

	private final transient List<FieldError> errors;

	InvalidDecisionException(List<FieldError> errors) {
		super("Invalid decision");
		this.errors = List.copyOf(errors);
	}

	List<FieldError> errors() {
		return errors;
	}

	/**
	 * Invalid field of a decision.
	 *
	 * @param field {@code outcome}, {@code ground} or {@code statement}
	 * @param code reason: {@code required}, {@code invalid} or {@code too-long}
	 */
	record FieldError(String field, String code) {
	}

}
