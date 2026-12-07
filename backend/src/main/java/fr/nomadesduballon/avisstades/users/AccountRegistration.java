package fr.nomadesduballon.avisstades.users;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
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

/**
 * Registers accounts, verifies their e-mail address and purges registrations that were never confirmed.
 */
@Service
class AccountRegistration {

	private static final Logger LOG = LoggerFactory.getLogger(AccountRegistration.class);

	static final String TERMS_VERSION = "2026-12-07-provisional";

	static final Duration LINK_VALIDITY = Duration.ofHours(24);

	static final Duration UNVERIFIED_RETENTION = Duration.ofDays(7);

	static final int EMAILS_PER_RECIPIENT_PER_DAY = 3;

	private final AccountRepository accounts;

	private final EmailVerificationTokenRepository tokens;

	private final PseudoReservationRepository reservations;

	private final VerificationTokens tokenGenerator;

	private final PasswordEncoder passwordEncoder;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final String baseUrl;

	private final RequestRateLimiter recipientLimiter;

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
	}

	/**
	 * Registers an account and requests its verification e-mail. The caller cannot tell whether the address
	 * already had an account: the pseudo becomes unavailable in every case, a verified owner receives an
	 * information e-mail, and an unverified registration is restarted with the new details.
	 *
	 * @throws PseudoAlreadyTakenException if another account or a recent registration uses the pseudo
	 * @throws WeakPasswordException if the password does not follow {@link PasswordPolicy}
	 */
	@Transactional
	void register(String pseudo, String email, String password) {
		Instant now = clock.instant();
		String normalizedPseudo = pseudo.strip();
		String normalizedEmail = normalize(email);
		Optional<Account> existing = accounts.findByEmailIgnoreCase(normalizedEmail);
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
			requestVerificationEmail(account);
		}
		else if (existing.get().isVerified()) {
			reservations.save(new PseudoReservation(key(normalizedPseudo), now.plus(UNVERIFIED_RETENTION)));
			Account account = existing.get();
			if (recipientLimiter.tryAcquire(account.getEmail())) {
				events.publishEvent(new RegistrationAttemptedWithExistingEmail(account.getPseudo(), account.getEmail()));
			}
		}
		else {
			Account account = existing.get();
			account.restartRegistration(normalizedPseudo, passwordHash, TERMS_VERSION, now);
			tokens.deleteUnusedOf(account.getId());
			requestVerificationEmail(account);
		}
	}

	/**
	 * Marks the account of a valid verification token as verified.
	 *
	 * @throws InvalidVerificationLinkException if the token is unknown, expired or already used
	 */
	@Transactional
	void verify(String token) {
		Instant now = clock.instant();
		EmailVerificationToken stored = tokens.findById(VerificationTokens.hash(token))
			.filter(candidate -> candidate.isUsable(now))
			.orElseThrow(InvalidVerificationLinkException::new);
		stored.use(now);
		accounts.findById(stored.getAccountId()).ifPresent(account -> account.verify(now));
	}

	/**
	 * Sends a new verification link if the address belongs to an unverified account; does nothing otherwise, so
	 * that the caller cannot learn which addresses have an account.
	 */
	@Transactional
	void resendVerificationEmail(String email) {
		accounts.findByEmailIgnoreCase(normalize(email))
			.filter(account -> !account.isVerified())
			.ifPresent(account -> {
				tokens.deleteUnusedOf(account.getId());
				requestVerificationEmail(account);
			});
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
				|| reservations.existsByPseudoKeyAndExpiresAtAfter(key(pseudo), now);
	}

	private void requestVerificationEmail(Account account) {
		if (!recipientLimiter.tryAcquire(account.getEmail())) {
			LOG.warn("Verification e-mail skipped: daily limit per recipient reached");
			return;
		}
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

	private static String key(String pseudo) {
		return pseudo.toLowerCase(Locale.ROOT);
	}

	private static String normalize(String email) {
		return email.strip().toLowerCase(Locale.ROOT);
	}

}
