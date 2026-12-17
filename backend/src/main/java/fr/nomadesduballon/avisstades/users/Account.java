package fr.nomadesduballon.avisstades.users;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Account of a supporter, created unverified and verified once its e-mail address is confirmed.
 */
@Entity
@Table(name = "user_account")
class Account {

	@Id
	private UUID id;

	private String pseudo;

	private String email;

	private String passwordHash;

	@Enumerated(EnumType.STRING)
	private AccountStatus status;

	private String termsVersion;

	private Instant termsAcceptedAt;

	private Instant createdAt;

	private Instant verifiedAt;

	@Enumerated(EnumType.STRING)
	private AccountRole role;

	private Instant roleChangedAt;

	protected Account() {
	}

	private Account(String pseudo, String email, String passwordHash, String termsVersion, Instant now) {
		this.id = UUID.randomUUID();
		this.pseudo = pseudo;
		this.email = email;
		this.passwordHash = passwordHash;
		this.status = AccountStatus.UNVERIFIED;
		this.role = AccountRole.MEMBER;
		this.termsVersion = termsVersion;
		this.termsAcceptedAt = now;
		this.createdAt = now;
	}

	/**
	 * The form in which e-mail addresses are stored and compared: without surrounding spaces and in lower case, the
	 * same for registration, sign-in and the slowdown of failed sign-ins.
	 */
	static String normalizeEmail(String email) {
		return email.strip().toLowerCase(Locale.ROOT);
	}

	static Account register(String pseudo, String email, String passwordHash, String termsVersion, Instant now) {
		return new Account(pseudo, email, passwordHash, termsVersion, now);
	}

	/**
	 * Restarts the registration of an unverified account with the details of a new registration, so that an account
	 * created with someone else's address is only bound to a password once its owner confirms the address.
	 */
	void restartRegistration(String pseudo, String passwordHash, String termsVersion, Instant now) {
		this.pseudo = pseudo;
		this.passwordHash = passwordHash;
		this.termsVersion = termsVersion;
		this.termsAcceptedAt = now;
		this.createdAt = now;
	}

	void verify(Instant now) {
		if (status == AccountStatus.UNVERIFIED) {
			status = AccountStatus.VERIFIED;
			verifiedAt = now;
		}
	}

	boolean isVerified() {
		return status == AccountStatus.VERIFIED;
	}

	UUID getId() {
		return id;
	}

	String getPseudo() {
		return pseudo;
	}

	String getEmail() {
		return email;
	}

	String getPasswordHash() {
		return passwordHash;
	}

	AccountRole getRole() {
		return role;
	}

	/**
	 * Gives the account a new role. A one-time code confirmed before the date of the change no longer counts.
	 */
	void changeRole(AccountRole role, Instant now) {
		this.role = role;
		this.roleChangedAt = now;
	}

	Instant getRoleChangedAt() {
		return roleChangedAt;
	}

	Instant getCreatedAt() {
		return createdAt;
	}

	AccountStatus getStatus() {
		return status;
	}

	String getTermsVersion() {
		return termsVersion;
	}

}
