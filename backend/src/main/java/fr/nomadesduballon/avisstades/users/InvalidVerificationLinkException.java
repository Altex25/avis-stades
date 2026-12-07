package fr.nomadesduballon.avisstades.users;

/**
 * Thrown when a verification link is unknown, expired or already used.
 */
class InvalidVerificationLinkException extends RuntimeException {

	InvalidVerificationLinkException() {
		super("Invalid verification link");
	}

}
