package fr.nomadesduballon.avisstades.users;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/**
 * One-time code sent to confirm a session; only its keyed hash is stored.
 */
@Entity
class OneTimeCode {

	@Id
	private UUID id;

	private UUID accountId;

	private String codeHmac;

	private Instant createdAt;

	private Instant expiresAt;

	private Instant usedAt;

	private int attempts;

	protected OneTimeCode() {
	}

	OneTimeCode(UUID accountId, String codeHmac, Instant createdAt, Instant expiresAt) {
		this.id = UUID.randomUUID();
		this.accountId = accountId;
		this.codeHmac = codeHmac;
		this.createdAt = createdAt;
		this.expiresAt = expiresAt;
	}

	UUID getId() {
		return id;
	}

	UUID getAccountId() {
		return accountId;
	}

	String getCodeHmac() {
		return codeHmac;
	}

	Instant getCreatedAt() {
		return createdAt;
	}

	Instant getExpiresAt() {
		return expiresAt;
	}

	Instant getUsedAt() {
		return usedAt;
	}

	int getAttempts() {
		return attempts;
	}

}
