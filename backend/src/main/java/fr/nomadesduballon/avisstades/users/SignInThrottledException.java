package fr.nomadesduballon.avisstades.users;

/**
 * Sign-in attempt refused because its address and client must still wait after repeated failures.
 */
class SignInThrottledException extends RuntimeException {

	private final long retryAfterSeconds;

	SignInThrottledException(long retryAfterSeconds) {
		super("Too many sign-in attempts", null, false, false);
		this.retryAfterSeconds = retryAfterSeconds;
	}

	long retryAfterSeconds() {
		return retryAfterSeconds;
	}

}
