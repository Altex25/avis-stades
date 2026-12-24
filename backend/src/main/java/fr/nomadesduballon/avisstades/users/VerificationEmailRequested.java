package fr.nomadesduballon.avisstades.users;

/**
 * Published when an unverified account needs a verification e-mail, after registration or on request.
 *
 * @param pseudo pseudo of the account
 * @param email address to send the e-mail to
 * @param verificationLink single-use link, valid for 24 hours
 */
public record VerificationEmailRequested(String pseudo, String email, String verificationLink) {

	/**
	 * Leaves the address and the link, which contains a valid token, out of logs and error messages.
	 */
	@Override
	public String toString() {
		return "VerificationEmailRequested[pseudo=" + pseudo + "]";
	}

}
