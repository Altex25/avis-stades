package fr.nomadesduballon.avisstades.notifications;

/**
 * An e-mail could not be delivered. It names only the kind of failure: the message of the mail server often quotes
 * the address, which must not reach the logs. Thrown by a listener, it leaves the event publication uncompleted.
 */
class EmailNotSentException extends RuntimeException {

	EmailNotSentException(Exception failure) {
		super("E-mail not sent: " + failure.getClass().getSimpleName(), null, false, false);
	}

}
