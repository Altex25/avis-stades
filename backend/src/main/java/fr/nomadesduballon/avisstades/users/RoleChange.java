package fr.nomadesduballon.avisstades.users;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Entry of the role-change log: who changed the role of which account, from which role to which, and when. The
 * accounts are forgotten, not the entry, when one of them is deleted.
 */
@Entity
@Table(name = "role_change")
class RoleChange {

	@Id
	private UUID id;

	private UUID accountId;

	private UUID authorId;

	@Enumerated(EnumType.STRING)
	@Column(name = "old_role")
	private AccountRole previousRole;

	@Enumerated(EnumType.STRING)
	private AccountRole newRole;

	private Instant changedAt;

	protected RoleChange() {
	}

	private RoleChange(UUID accountId, UUID authorId, AccountRole previousRole, AccountRole newRole, Instant now) {
		this.id = UUID.randomUUID();
		this.accountId = accountId;
		this.authorId = authorId;
		this.previousRole = previousRole;
		this.newRole = newRole;
		this.changedAt = now;
	}

	static RoleChange of(UUID accountId, UUID authorId, AccountRole previousRole, AccountRole newRole, Instant now) {
		return new RoleChange(accountId, authorId, previousRole, newRole, now);
	}

	UUID getAccountId() {
		return accountId;
	}

	UUID getAuthorId() {
		return authorId;
	}

	AccountRole getPreviousRole() {
		return previousRole;
	}

	AccountRole getNewRole() {
		return newRole;
	}

	Instant getChangedAt() {
		return changedAt;
	}

}
