package fr.nomadesduballon.avisstades.users;

import java.time.Instant;

/**
 * Entry of the role-change log as administrators see it.
 *
 * @param changedAt date of the change
 * @param authorPseudo pseudo of the administrator who made it, {@code null} if that account was deleted
 * @param accountPseudo pseudo of the account whose role changed, {@code null} if it was deleted
 * @param previousRole role before the change
 * @param newRole role after the change
 */
record RoleChangeView(Instant changedAt, String authorPseudo, String accountPseudo, AccountRole previousRole,
		AccountRole newRole) {
}
