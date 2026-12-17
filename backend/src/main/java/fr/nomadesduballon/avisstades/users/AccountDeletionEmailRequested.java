package fr.nomadesduballon.avisstades.users;

import java.time.Instant;

/**
 * Published when an account is deleted, so that its former holder is told by e-mail. The address is kept only in
 * this publication, until the e-mail is sent.
 *
 * @param pseudo pseudo of the deleted account
 * @param email address of the deleted account
 * @param deletedAt date of the deletion
 */
public record AccountDeletionEmailRequested(String pseudo, String email, Instant deletedAt) {

	/**
	 * Leaves the pseudo and the address out of logs and error messages.
	 */
	@Override
	public String toString() {
		return "AccountDeletionEmailRequested[deletedAt=" + deletedAt + "]";
	}

}
