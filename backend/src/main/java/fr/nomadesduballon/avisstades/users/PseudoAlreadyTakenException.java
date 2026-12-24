package fr.nomadesduballon.avisstades.users;

/**
 * Thrown when a registration uses a pseudo that another account already has.
 */
class PseudoAlreadyTakenException extends RuntimeException {

	PseudoAlreadyTakenException() {
		super("Pseudo already taken");
	}

}
