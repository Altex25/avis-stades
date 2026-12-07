package fr.nomadesduballon.avisstades.users;

/**
 * Thrown when a client exceeds the rate limit of an endpoint.
 */
class TooManyRequestsException extends RuntimeException {

	TooManyRequestsException() {
		super("Too many requests");
	}

}
