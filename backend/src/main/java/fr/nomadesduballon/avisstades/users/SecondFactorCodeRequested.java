package fr.nomadesduballon.avisstades.users;

/**
 * Published when a moderator or an administrator asks for a one-time code to confirm their session.
 *
 * @param pseudo pseudo of the account
 * @param email address to send the code to
 * @param code the six digits, valid for five minutes
 */
public record SecondFactorCodeRequested(String pseudo, String email, String code) {

	/**
	 * Leaves the address and the code out of logs and error messages.
	 */
	@Override
	public String toString() {
		return "SecondFactorCodeRequested[pseudo=" + pseudo + "]";
	}

}
