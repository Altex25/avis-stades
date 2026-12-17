package fr.nomadesduballon.avisstades.users;

import java.time.Instant;
import java.util.UUID;

/**
 * Published when the holder of an account deletes it, so that every module erases or anonymizes what it keeps about
 * the account. It carries no personal data: the account no longer exists when it is read.
 *
 * @param accountId identifier of the deleted account
 * @param deletedAt date of the deletion
 */
public record AccountDeleted(UUID accountId, Instant deletedAt) {
}
