package fr.nomadesduballon.avisstades.users;

import java.time.Instant;
import java.util.UUID;

/**
 * Published when an administrator changes the role of an account, so that its holder is told by e-mail.
 *
 * @param accountId identifier of the account
 * @param pseudo pseudo of the account
 * @param email address of the account
 * @param previousRole role before the change: {@code MEMBER}, {@code MODERATOR} or {@code ADMIN}
 * @param newRole role after the change
 * @param changedAt date of the change
 */
public record AccountRoleChanged(UUID accountId, String pseudo, String email, String previousRole, String newRole,
		Instant changedAt) {

	/**
	 * Leaves the address out of logs and error messages.
	 */
	@Override
	public String toString() {
		return "AccountRoleChanged[accountId=" + accountId + ", previousRole=" + previousRole + ", newRole=" + newRole
				+ "]";
	}

}
