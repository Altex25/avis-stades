package fr.nomadesduballon.avisstades.users;

/**
 * Raised when an account asks for a new one-time code too soon after the previous one, or too often in an hour.
 */
class CodeRequestThrottledException extends RuntimeException {

	private final long retryAfterSeconds;

	CodeRequestThrottledException(long retryAfterSeconds) {
		super("One-time code requested too often");
		this.retryAfterSeconds = retryAfterSeconds;
	}

	long retryAfterSeconds() {
		return retryAfterSeconds;
	}

}
