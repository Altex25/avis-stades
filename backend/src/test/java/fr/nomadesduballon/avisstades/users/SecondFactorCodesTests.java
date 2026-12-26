package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atMost;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import fr.nomadesduballon.avisstades.MutableClock;
import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.users.SecondFactorCodes.Accepted;
import fr.nomadesduballon.avisstades.users.SecondFactorCodes.Rejected;
import fr.nomadesduballon.avisstades.users.SecondFactorCodes.Unusable;

@Import({ TestcontainersConfiguration.class, AccountRegistrationTests.Clocks.class })
@SpringBootTest
@RecordApplicationEvents
class SecondFactorCodesTests {

	@Autowired
	SecondFactorCodes secondFactorCodes;

	@MockitoSpyBean
	OneTimeCodes codes;

	@Autowired
	OneTimeCodeRepository repository;

	@Autowired
	AccountRepository accounts;

	@Autowired
	MutableClock clock;

	@Autowired
	ApplicationEvents events;

	@MockitoBean
	JavaMailSender mailSender;

	private UUID sophie;

	private UUID karim;

	@BeforeEach
	void createAccounts() {
		sophie = createAccount("Sophie.codes", "sophie.codes@example.org");
		karim = createAccount("Karim.codes", "karim.codes@example.org");
	}

	@AfterEach
	void deleteAccounts() {
		accounts.deleteAll();
	}

	@Test
	void acceptsTheRightCodeWithinFiveMinutesOnce() {
		Issued issued = issue(sophie);
		clock.advance(Duration.ofMinutes(4).plusSeconds(59));

		assertThat(secondFactorCodes.check(issued.id(), sophie, issued.code())).isInstanceOf(Accepted.class);
		assertThat(secondFactorCodes.check(issued.id(), sophie, issued.code()))
			.isEqualTo(new Unusable(Unusable.Reason.USED));
	}

	@Test
	void rejectsAnExpiredCode() {
		Issued issued = issue(sophie);
		clock.advance(Duration.ofMinutes(5));

		assertThat(secondFactorCodes.check(issued.id(), sophie, issued.code()))
			.isEqualTo(new Unusable(Unusable.Reason.EXPIRED));
	}

	@Test
	void countsWrongCodesAndGivesUpAfterTheFifth() {
		Issued issued = issue(sophie);
		String wrong = issued.code().equals("000000") ? "111111" : "000000";

		for (int remaining = 4; remaining >= 1; remaining--) {
			assertThat(secondFactorCodes.check(issued.id(), sophie, wrong)).isEqualTo(new Rejected(remaining));
		}
		assertThat(secondFactorCodes.check(issued.id(), sophie, wrong))
			.isEqualTo(new Unusable(Unusable.Reason.EXHAUSTED));
		assertThat(secondFactorCodes.check(issued.id(), sophie, issued.code()))
			.isEqualTo(new Unusable(Unusable.Reason.EXHAUSTED));
	}

	@Test
	void comparesNoMoreCodesThanTheAllowedAttemptsUnderSimultaneousRequests() throws Exception {
		Issued issued = issue(sophie);
		clearInvocations(codes);
		List<Callable<Object>> attempts = IntStream.range(0, 20)
			.mapToObj(attempt -> "%06d".formatted(attempt))
			.filter(code -> !code.equals(issued.code()))
			.<Callable<Object>>map(code -> () -> secondFactorCodes.check(issued.id(), sophie, code))
			.toList();

		try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
			for (var outcome : pool.invokeAll(attempts)) {
				outcome.get();
			}
		}

		verify(codes, atMost(5)).hmac(anyString());
		assertThat(repository.findById(issued.id()).orElseThrow().getAttempts()).isEqualTo(5);
	}

	@Test
	void locksCodeRequestsForADayAfterThreeExhaustedCodes() {
		for (int round = 0; round < 3; round++) {
			Issued issued = issue(sophie);
			String wrong = issued.code().equals("000000") ? "111111" : "000000";
			for (int attempt = 0; attempt < 5; attempt++) {
				secondFactorCodes.check(issued.id(), sophie, wrong);
			}
			clock.advance(Duration.ofMinutes(21));
		}

		assertThatExceptionOfType(CodeRequestThrottledException.class).isThrownBy(() -> secondFactorCodes.issue(sophie))
			.satisfies(exception -> assertThat(exception.retryAfterSeconds())
				.isEqualTo(Duration.ofHours(24).minusMinutes(63).toSeconds()));
		assertThat(issue(karim).code()).matches("\\d{6}");
		clock.advance(Duration.ofHours(24).minusMinutes(63));
		assertThat(issue(sophie).code()).matches("\\d{6}");
	}

	@Test
	void voidsTheEarlierCodeWhenANewOneIsIssued() {
		Issued first = issue(sophie);
		clock.advance(Duration.ofSeconds(60));
		Issued second = issue(sophie);

		assertThat(secondFactorCodes.check(first.id(), sophie, first.code()))
			.isEqualTo(new Unusable(Unusable.Reason.EXPIRED));
		assertThat(secondFactorCodes.check(second.id(), sophie, second.code())).isInstanceOf(Accepted.class);
	}

	@Test
	void refusesACodeOfAnotherAccount() {
		Issued issued = issue(sophie);

		assertThat(secondFactorCodes.check(issued.id(), karim, issued.code()))
			.isEqualTo(new Unusable(Unusable.Reason.UNKNOWN));
		assertThat(secondFactorCodes.check(issued.id(), sophie, issued.code())).isInstanceOf(Accepted.class);
	}

	@Test
	void refusesANewCodeWithinSixtySeconds() {
		issue(sophie);
		clock.advance(Duration.ofSeconds(20));

		assertThatExceptionOfType(CodeRequestThrottledException.class).isThrownBy(() -> secondFactorCodes.issue(sophie))
			.satisfies(exception -> assertThat(exception.retryAfterSeconds()).isEqualTo(40));
	}

	@Test
	void refusesASixthCodeWithinAnHour() {
		for (int code = 1; code <= 5; code++) {
			issue(sophie);
			clock.advance(Duration.ofMinutes(10));
		}

		assertThatExceptionOfType(CodeRequestThrottledException.class).isThrownBy(() -> secondFactorCodes.issue(sophie))
			.satisfies(exception -> assertThat(exception.retryAfterSeconds()).isEqualTo(600));
		clock.advance(Duration.ofMinutes(10));
		assertThat(issue(sophie).code()).matches("\\d{6}");
	}

	@Test
	void sendsOneCodeForRequestsMadeAtTheSameInstant() throws Exception {
		Callable<Boolean> request = () -> {
			try {
				secondFactorCodes.issue(sophie);
				return true;
			}
			catch (CodeRequestThrottledException exception) {
				return false;
			}
		};
		int sent = 0;
		try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
			for (var answer : executor.invokeAll(Collections.nCopies(8, request))) {
				sent += answer.get() ? 1 : 0;
			}
		}

		assertThat(sent).isEqualTo(1);
	}

	@Test
	void storesOnlyTheHmacOfTheCode() {
		Issued issued = issue(sophie);

		OneTimeCode stored = repository.findById(issued.id()).orElseThrow();
		assertThat(stored.getCodeHmac()).isEqualTo(codes.hmac(issued.code())).doesNotContain(issued.code());
	}

	@Test
	void purgesCodesExpiredForMoreThanADay() {
		Issued old = issue(sophie);
		clock.advance(Duration.ofHours(24).plusMinutes(6));
		Issued recent = issue(karim);
		clock.advance(Duration.ofMinutes(10));

		secondFactorCodes.purge();

		assertThat(repository.findById(old.id())).isEmpty();
		assertThat(repository.findById(recent.id())).isPresent();
	}

	private Issued issue(UUID accountId) {
		UUID id = secondFactorCodes.issue(accountId).id();
		String code = events.stream(SecondFactorCodeRequested.class)
			.reduce((first, second) -> second)
			.orElseThrow()
			.code();
		return new Issued(id, code);
	}

	private record Issued(UUID id, String code) {
	}

	private UUID createAccount(String pseudo, String email) {
		Account account = Account.register(pseudo, email, "{noop}unused", "2026-12-01", clock.instant());
		account.verify(clock.instant());
		account.changeRole(AccountRole.MODERATOR, clock.instant());
		return accounts.save(account).getId();
	}

}
