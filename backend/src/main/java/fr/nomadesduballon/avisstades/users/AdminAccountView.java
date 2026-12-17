package fr.nomadesduballon.avisstades.users;

import java.time.Instant;
import java.util.UUID;

/**
 * Account as administrators see it: its address is always masked.
 *
 * @param id identifier of the account
 * @param pseudo pseudo of the account
 * @param maskedEmail address of the account, masked as in {@code s•••@exemple.fr}
 * @param role current role
 * @param registeredAt date of registration
 * @param roleChangedAt date of the last change of role, {@code null} if it never changed through the platform
 */
record AdminAccountView(UUID id, String pseudo, String maskedEmail, AccountRole role, Instant registeredAt,
		Instant roleChangedAt) {

	static AdminAccountView of(Account account) {
		return new AdminAccountView(account.getId(), account.getPseudo(),
				SecondFactorController.maskedEmail(account.getEmail()), account.getRole(), account.getCreatedAt(),
				account.getRoleChangedAt());
	}

}
