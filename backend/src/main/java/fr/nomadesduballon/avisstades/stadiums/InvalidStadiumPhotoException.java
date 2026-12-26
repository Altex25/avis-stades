package fr.nomadesduballon.avisstades.stadiums;

import java.util.List;

/**
 * A stadium photo or its credit breaks one or more rules; every invalid field is listed.
 */
class InvalidStadiumPhotoException extends RuntimeException {

	private final transient List<FieldError> errors;

	InvalidStadiumPhotoException(List<FieldError> errors) {
		super("Invalid stadium photo");
		this.errors = List.copyOf(errors);
	}

	List<FieldError> errors() {
		return errors;
	}

	/**
	 * Invalid field of a stadium photo.
	 *
	 * @param field {@code photo}, {@code author}, {@code licence} or {@code source}
	 * @param code reason: {@code required}, {@code too-long}, {@code invalid}, and for the photo {@code too-large},
	 * {@code too-small} or {@code not-landscape}
	 */
	record FieldError(String field, String code) {
	}

}
