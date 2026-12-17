package fr.nomadesduballon.avisstades.users;

import java.util.UUID;

/**
 * Raised when a change of role would leave the platform without an administrator.
 */
class LastAdminException extends RuntimeException {

	private final UUID accountId;

	LastAdminException(UUID accountId) {
		super("Last administrator");
		this.accountId = accountId;
	}

	UUID accountId() {
		return accountId;
	}

}

/**
 * Raised when the role of an account whose address is not confirmed would change.
 */
class AccountNotVerifiedException extends RuntimeException {

	AccountNotVerifiedException() {
		super("Unverified account");
	}

}

/**
 * Raised when an administration request names an account that does not exist.
 */
class AccountNotFoundException extends RuntimeException {

	AccountNotFoundException() {
		super("Unknown account");
	}

}
