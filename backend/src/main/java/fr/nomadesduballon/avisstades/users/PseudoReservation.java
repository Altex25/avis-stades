package fr.nomadesduballon.avisstades.users;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/**
 * Pseudo held for a while by a registration that created no account, so that the pseudo becomes unavailable
 * whether or not the e-mail address already had an account.
 */
@Entity
class PseudoReservation {

	@Id
	private String pseudoKey;

	private Instant expiresAt;

	protected PseudoReservation() {
	}

	PseudoReservation(String pseudoKey, Instant expiresAt) {
		this.pseudoKey = pseudoKey;
		this.expiresAt = expiresAt;
	}

}
