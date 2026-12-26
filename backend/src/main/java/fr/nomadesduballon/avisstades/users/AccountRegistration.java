package fr.nomadesduballon.avisstades.users;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import fr.nomadesduballon.avisstades.RequestRateLimiter;

/**
 * Registers accounts, verifies their e-mail address and purges registrations that were never confirmed.
 */
@Service
class AccountRegistration {

	private static final Logger LOG = LoggerFactory.getLogger(AccountRegistration.class);

	static final String TERMS_VERSION = "2026-12-26c-provisional";

	static final Duration LINK_VALIDITY = Duration.ofHours(24);

	static final Duration UNVERIFIED_RETENTION = Duration.ofDays(7);

	static final int EMAILS_PER_RECIPIENT_PER_DAY = 3;

	static final int CONFIRMATIONS_PER_ACCOUNT_PER_HOUR = 10;

	private final AccountRepository accounts;

	private final EmailVerificationTokenRepository tokens;

	private final PseudoReservationRepository reservations;

	private final VerificationTokens tokenGenerator;

	private final PasswordEncoder passwordEncoder;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final String baseUrl;

	private final RequestRateLimiter recipientLimiter;

	private final RequestRateLimiter confirmationLimiter;

	AccountRegistration(AccountRepository accounts, EmailVerificationTokenRepository tokens,
			PseudoReservationRepository reservations, VerificationTokens tokenGenerator,
			PasswordEncoder passwordEncoder, ApplicationEventPublisher events, Clock clock,
			@Value("${app.base-url}") String baseUrl) {
		this.accounts = accounts;
		this.tokens = tokens;
		this.reservations = reservations;
		this.tokenGenerator = tokenGenerator;
		this.passwordEncoder = passwordEncoder;
		this.events = events;
		this.clock = clock;
		this.baseUrl = baseUrl;
		this.recipientLimiter = new RequestRateLimiter(clock, Duration.ofDays(1), EMAILS_PER_RECIPIENT_PER_DAY);
		this.confirmationLimiter = new RequestRateLimiter(clock, Duration.ofHours(1),
				CONFIRMATIONS_PER_ACCOUNT_PER_HOUR);
	}

	/**
	 * Registers an account and requests its verification e-mail. The caller cannot tell whether the address
	 * already had an account: the pseudo becomes unavailable in every case, a verified owner receives an
	 * information e-mail, and an unverified registration is restarted with the new details, unless its address has
	 * received all its e-mails of the day: the last link sent then stays usable, with the details it was sent for.
	 *
	 * @throws PseudoAlreadyTakenException if another account or a recent registration uses the pseudo
	 * @throws WeakPasswordException if the password does not follow {@link PasswordPolicy}
	 */
	@Transactional
	void register(String pseudo, String email, String password) {
		Instant now = clock.instant();
		String normalizedPseudo = pseudo.strip();
		String normalizedEmail = Account.normalizeEmail(email);
		Optional<Account> existing = accounts.findByNormalizedEmail(normalizedEmail);
		boolean ownPseudo = existing.filter(account -> !account.isVerified())
			.map(account -> account.getPseudo().equalsIgnoreCase(normalizedPseudo))
			.orElse(false);
		if (!ownPseudo && isTaken(normalizedPseudo, now)) {
			throw new PseudoAlreadyTakenException();
		}
		if (PasswordPolicy.isTooLong(password)) {
			throw WeakPasswordException.tooLong();
		}
		if (!PasswordPolicy.isStrong(password)) {
			throw WeakPasswordException.weak();
		}
		String passwordHash = passwordEncoder.encode(password);
		if (existing.isEmpty()) {
			Account account = accounts.save(
					Account.register(normalizedPseudo, normalizedEmail, passwordHash, TERMS_VERSION, now));
			if (canReceiveAnEmail(account)) {
				sendNewLink(account);
			}
		}
		else if (existing.get().isVerified()) {
			reservations.save(new PseudoReservation(PseudoReservation.key(normalizedPseudo), now.plus(UNVERIFIED_RETENTION)));
			Account account = existing.get();
			if (recipientLimiter.tryAcquire(account.getEmail())) {
				events.publishEvent(new RegistrationAttemptedWithExistingEmail(account.getPseudo(), account.getEmail()));
			}
		}
		else {
			Account account = existing.get();
			if (canReceiveAnEmail(account)) {
				account.restartRegistration(normalizedPseudo, passwordHash, TERMS_VERSION, now);
				sendNewLink(account);
			}
		}
	}

	/**
	 * Marks the account of a valid verification token as verified, for the person who chose its password: someone
	 * else may have restarted the registration of the address since.
	 *
	 * @throws InvalidVerificationLinkException if the token is unknown, expired or already used
	 * @throws TooManyRequestsException if too many passwords were tried for the account
	 * @throws WrongPasswordException if the password is not the one of the registration
	 */
	@Transactional
	void verify(String token, String password) {
		Instant now = clock.instant();
		EmailVerificationToken stored = tokens.findById(VerificationTokens.hash(token))
			.filter(candidate -> candidate.isUsable(now))
			.orElseThrow(InvalidVerificationLinkException::new);
		Account account = accounts.findById(stored.getAccountId()).orElseThrow(InvalidVerificationLinkException::new);
		if (!confirmationLimiter.tryAcquire(account.getId().toString())) {
			LOG.warn("Confirmation refused for account {}: too many passwords tried", account.getId());
			throw new TooManyRequestsException();
		}
		if (!passwordEncoder.matches(password, account.getPasswordHash())) {
			LOG.warn("Confirmation refused for account {}: wrong password", account.getId());
			throw new WrongPasswordException();
		}
		stored.use(now);
		account.verify(now);
	}

	/**
	 * Sends a new verification link if the address belongs to an unverified account and may still receive an e-mail
	 * today; does nothing otherwise, so that the caller cannot learn which addresses have an account.
	 */
	@Transactional
	void resendVerificationEmail(String email) {
		accounts.findByNormalizedEmail(Account.normalizeEmail(email))
			.filter(account -> !account.isVerified() && canReceiveAnEmail(account))
			.ifPresent(this::sendNewLink);
	}

	/**
	 * Deletes the registrations never confirmed within {@link #UNVERIFIED_RETENTION}, the used or expired tokens
	 * and the expired pseudo reservations, every night.
	 */
	@Scheduled(cron = "${app.purge.cron:0 30 3 * * *}")
	@Transactional
	void purge() {
		Instant now = clock.instant();
		int purgedTokens = tokens.deleteUsedOrExpired(now);
		int purgedAccounts = accounts.deleteUnverifiedCreatedBefore(now.minus(UNVERIFIED_RETENTION));
		int purgedReservations = reservations.deleteExpired(now);
		LOG.info("Purged {} unverified accounts, {} verification tokens and {} pseudo reservations", purgedAccounts,
				purgedTokens, purgedReservations);
	}

	private boolean isTaken(String pseudo, Instant now) {
		return accounts.existsByPseudoIgnoreCase(pseudo)
				|| reservations.existsByPseudoKeyAndExpiresAtAfter(PseudoReservation.key(pseudo), now);
	}

	private boolean canReceiveAnEmail(Account account) {
		if (recipientLimiter.tryAcquire(account.getEmail())) {
			return true;
		}
		LOG.warn("Verification e-mail skipped: daily limit per recipient reached");
		return false;
	}

	private void sendNewLink(Account account) {
		tokens.deleteUnusedOf(account.getId());
		String token = tokenGenerator.generate();
		tokens.save(new EmailVerificationToken(VerificationTokens.hash(token), account.getId(),
				clock.instant().plus(LINK_VALIDITY)));
		String link = UriComponentsBuilder.fromUriString(baseUrl)
			.path("/verification")
			.queryParam("jeton", token)
			.build()
			.toUriString();
		events.publishEvent(new VerificationEmailRequested(account.getPseudo(), account.getEmail(), link));
	}

}
