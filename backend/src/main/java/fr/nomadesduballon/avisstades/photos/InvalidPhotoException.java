package fr.nomadesduballon.avisstades.photos;

/**
 * A file cannot be kept as a photo.
 */
public class InvalidPhotoException extends RuntimeException {

	private final String code;

	InvalidPhotoException(String code) {
		super("Photo refused: " + code);
		this.code = code;
	}

	/**
	 * Stable reason: {@code invalid} when it is not a readable JPEG, {@code too-large} when it exceeds the limits,
	 * {@code not-landscape} or {@code too-small} when it does not suit its format.
	 */
	public String code() {
		return code;
	}

}
