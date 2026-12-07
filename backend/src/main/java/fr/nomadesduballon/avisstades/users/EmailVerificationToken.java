package fr.nomadesduballon.avisstades.users;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/**
 * Single-use e-mail verification token; only its SHA-256 hash is stored.
 */
@Entity
class EmailVerificationToken {

	@Id
	private String tokenHash;

	private UUID accountId;

	private Instant expiresAt;

	private Instant usedAt;

	protected EmailVerificationToken() {
	}

	EmailVerificationToken(String tokenHash, UUID accountId, Instant expiresAt) {
		this.tokenHash = tokenHash;
		this.accountId = accountId;
		this.expiresAt = expiresAt;
	}

	boolean isUsable(Instant now) {
		return usedAt == null && now.isBefore(expiresAt);
	}

	void use(Instant now) {
		usedAt = now;
	}

	UUID getAccountId() {
		return accountId;
	}

}
