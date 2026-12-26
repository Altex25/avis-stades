package fr.nomadesduballon.avisstades.users;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issues and checks the one-time codes that confirm a moderator's or an administrator's session. A code is valid
 * for five minutes, once, and for five attempts; a new code voids the previous ones. An account may ask for a new
 * code a minute after the previous one, and for five codes an hour; after three codes used up by wrong attempts, it
 * gets no new code for a day. The code itself only leaves this class in the event that has it e-mailed. Expired codes
 * are deleted a day later.
 */
@Service
class SecondFactorCodes {

	static final Duration VALIDITY = Duration.ofMinutes(5);

	static final int MAX_ATTEMPTS = 5;

	static final Duration RESEND_DELAY = Duration.ofSeconds(60);

	static final int CODES_PER_HOUR = 5;

	static final Duration RETENTION = Duration.ofHours(24);

	static final int EXHAUSTED_CODES_BEFORE_LOCK = 3;

	static final Duration LOCK = Duration.ofHours(24);

	private static final Duration HOUR = Duration.ofHours(1);

	private static final Logger LOG = LoggerFactory.getLogger(SecondFactorCodes.class);

	private final OneTimeCodeRepository repository;

	private final OneTimeCodes codes;

	private final AccountRepository accounts;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	SecondFactorCodes(OneTimeCodeRepository repository, OneTimeCodes codes, AccountRepository accounts,
			ApplicationEventPublisher events, Clock clock) {
		this.repository = repository;
		this.codes = codes;
		this.accounts = accounts;
		this.events = events;
		this.clock = clock;
	}

	@Transactional
	IssuedCode issue(UUID accountId) {
		Account account = accounts.findLockedById(accountId).orElseThrow();
		Instant now = clock.instant();
		List<Instant> exhausted = repository.exhaustedSince(accountId, now.minus(LOCK), MAX_ATTEMPTS);
		if (exhausted.size() >= EXHAUSTED_CODES_BEFORE_LOCK) {
			LOG.warn("Second-factor codes locked for account {} after {} exhausted codes in a day", accountId,
					exhausted.size());
			throw new CodeRequestThrottledException(secondsUntil(exhausted.getFirst().plus(LOCK), now));
		}
		Optional<OneTimeCode> last = repository.findFirstByAccountIdOrderByCreatedAtDesc(accountId);
		if (last.isPresent() && last.get().getCreatedAt().plus(RESEND_DELAY).isAfter(now)) {
			throw new CodeRequestThrottledException(secondsUntil(last.get().getCreatedAt().plus(RESEND_DELAY), now));
		}
		Instant windowStart = now.minus(HOUR);
		if (repository.countByAccountIdAndCreatedAtAfter(accountId, windowStart) >= CODES_PER_HOUR) {
			Instant oldest = repository.findFirstByAccountIdAndCreatedAtAfterOrderByCreatedAtAsc(accountId, windowStart)
				.orElseThrow()
				.getCreatedAt();
			throw new CodeRequestThrottledException(secondsUntil(oldest.plus(HOUR), now));
		}
		repository.expireUnusedOf(accountId, now);
		String code = codes.generate();
		OneTimeCode saved = repository.save(new OneTimeCode(accountId, codes.hmac(code), now, now.plus(VALIDITY)));
		events.publishEvent(new SecondFactorCodeRequested(account.getPseudo(), account.getEmail(), code));
		return new IssuedCode(saved.getId(), account.getEmail(), saved.getExpiresAt());
	}

	@Transactional
	CodeCheck check(UUID codeId, UUID accountId, String code) {
		Instant now = clock.instant();
		if (repository.recordAttempt(codeId, accountId, now, MAX_ATTEMPTS) == 0) {
			return new Unusable(repository.findById(codeId)
				.filter(stored -> stored.getAccountId().equals(accountId))
				.map(stored -> unusableReason(stored, now))
				.orElse(Unusable.Reason.UNKNOWN));
		}
		if (repository.consume(codeId, accountId, codes.hmac(code), now) == 1) {
			return new Accepted();
		}
		int remaining = MAX_ATTEMPTS - repository.findById(codeId).orElseThrow().getAttempts();
		return remaining > 0 ? new Rejected(remaining) : new Unusable(Unusable.Reason.EXHAUSTED);
	}

	/**
	 * Deletes the codes expired for more than {@link #RETENTION}, every night.
	 */
	@Scheduled(cron = "${app.purge.cron:0 30 3 * * *}")
	@Transactional
	void purge() {
		int purged = repository.deleteExpiredBefore(clock.instant().minus(RETENTION));
		LOG.info("Purged {} one-time codes", purged);
	}

	private static Unusable.Reason unusableReason(OneTimeCode code, Instant now) {
		if (code.getUsedAt() != null) {
			return Unusable.Reason.USED;
		}
		if (code.getAttempts() >= MAX_ATTEMPTS) {
			return Unusable.Reason.EXHAUSTED;
		}
		return Unusable.Reason.EXPIRED;
	}

	private static long secondsUntil(Instant instant, Instant now) {
		return (Duration.between(now, instant).toMillis() + 999) / 1000;
	}

	/**
	 * A code just issued and sent by e-mail ({@link SecondFactorCodeRequested}).
	 *
	 * @param id identifier of the code, kept in the session that asked for it
	 * @param email address the code is sent to
	 * @param expiresAt end of validity
	 */
	record IssuedCode(UUID id, String email, Instant expiresAt) {

		@Override
		public String toString() {
			return "IssuedCode[id=" + id + "]";
		}

	}

	/**
	 * Outcome of a code check.
	 */
	sealed interface CodeCheck permits Accepted, Rejected, Unusable {

	}

	/**
	 * The code was right and is now used.
	 */
	record Accepted() implements CodeCheck {

	}

	/**
	 * The code was wrong; it may still be tried.
	 *
	 * @param remainingAttempts attempts left for this code
	 */
	record Rejected(int remainingAttempts) implements CodeCheck {

	}

	/**
	 * The code cannot be used any more, or never could: a new code is needed.
	 *
	 * @param reason why, for the log
	 */
	record Unusable(Reason reason) implements CodeCheck {

		enum Reason {

			EXPIRED, USED, EXHAUSTED, UNKNOWN

		}

	}

}
