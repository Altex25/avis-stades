package fr.nomadesduballon.avisstades.users;

/**
 * The password given to confirm an action is not the one of the account.
 */
class WrongPasswordException extends RuntimeException {

	WrongPasswordException() {
		super("Wrong password");
	}

}
