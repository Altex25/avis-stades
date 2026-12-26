package fr.nomadesduballon.avisstades.moderation;

import java.util.List;

/**
 * A report breaks one or more rules; every invalid field is listed.
 */
class InvalidReportException extends RuntimeException {

	private final transient List<FieldError> errors;

	InvalidReportException(List<FieldError> errors) {
		super("Invalid report");
		this.errors = List.copyOf(errors);
	}

	List<FieldError> errors() {
		return errors;
	}

	/**
	 * Invalid field of a report.
	 *
	 * @param field {@code reason} or {@code details}
	 * @param code reason: {@code required}, {@code invalid} or {@code too-long}
	 */
	record FieldError(String field, String code) {
	}

}
