package fr.nomadesduballon.avisstades.users;

/**
 * Raised when a member asks for a one-time code, which only moderators and administrators need.
 */
class SecondFactorNotAllowedException extends RuntimeException {

	SecondFactorNotAllowedException() {
		super("Only moderators and administrators confirm their session with a code");
	}

}

/**
 * Raised when a one-time code is wrong but may still be tried.
 */
class InvalidCodeException extends RuntimeException {

	private final int remainingAttempts;

	InvalidCodeException(int remainingAttempts) {
		super("Wrong one-time code");
		this.remainingAttempts = remainingAttempts;
	}

	int remainingAttempts() {
		return remainingAttempts;
	}

}

/**
 * Raised when no usable one-time code matches the session: expired, already used, out of attempts or never sent.
 */
class CodeExpiredException extends RuntimeException {

	CodeExpiredException() {
		super("No usable one-time code");
	}

}
