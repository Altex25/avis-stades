package fr.nomadesduballon.avisstades.users;

/**
 * Thrown when a password does not follow {@link PasswordPolicy}.
 */
class WeakPasswordException extends RuntimeException {

	private final String code;

	private WeakPasswordException(String code) {
		super("Password refused: " + code);
		this.code = code;
	}

	static WeakPasswordException weak() {
		return new WeakPasswordException("weak");
	}

	static WeakPasswordException tooLong() {
		return new WeakPasswordException("too-long");
	}

	/**
	 * Reason given to the client: {@code weak} or {@code too-long}.
	 */
	String code() {
		return code;
	}

}
