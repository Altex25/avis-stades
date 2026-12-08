package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import fr.nomadesduballon.avisstades.MutableClock;
import fr.nomadesduballon.avisstades.TestcontainersConfiguration;

@Import({ TestcontainersConfiguration.class, AccountRegistrationTests.Clocks.class })
@SpringBootTest
@AutoConfigureMockMvc
@RecordApplicationEvents
@ExtendWith(OutputCaptureExtension.class)
class SecondFactorTests {

	private static final AtomicInteger SEQUENCE = new AtomicInteger();

	@Autowired
	MockMvcTester mvc;

	@Autowired
	AccountRepository accounts;

	@Autowired
	PasswordEncoder passwordEncoder;

	@Autowired
	MutableClock clock;

	@Autowired
	ApplicationEvents events;

	@MockitoBean
	JavaMailSender mailSender;

	private final int test = SEQUENCE.incrementAndGet();

	private SignedInTestSupport support() {
		return new SignedInTestSupport(mvc, accounts, passwordEncoder, clock, "10.3.0." + test);
	}

	private final String sophie = "sophie.code" + test + "@example.org";

	@AfterEach
	void deleteAccounts() {
		accounts.deleteAll();
		clock.advance(Duration.ofHours(2));
	}

	@Test
	void confirmsTheSessionWithTheCodeSentByEmail() {
		SignedIn signedIn = signIn(AccountRole.MODERATOR);
		assertThat(requestCode(signedIn)).hasStatus(HttpStatus.ACCEPTED)
			.bodyJson()
			.extractingPath("$.maskedEmail")
			.isEqualTo("s•••@example.org");
		String identifierBefore = signedIn.session().getId();

		MvcTestResult result = confirm(signedIn, sentCode());

		assertThat(result).hasStatus(HttpStatus.OK).bodyJson().extractingPath("$.secondFactor").isEqualTo(true);
		assertThat(SignedInTestSupport.session(result).getId()).isNotEqualTo(identifierBefore);
		assertThat(result.getResponse().getCookies()).anyMatch(cookie -> cookie.getName().equals("XSRF-TOKEN"));
		assertThat(support().currentSession(signedIn.session()))
			.bodyJson()
			.extractingPath("$.secondFactor")
			.isEqualTo(true);
	}

	@Test
	void addsATypedFactorAuthority() {
		SignedIn signedIn = signIn(AccountRole.MODERATOR);
		requestCode(signedIn);

		confirm(signedIn, sentCode());

		Authentication authentication = SignedInTestSupport.securityContext(signedIn.session()).getAuthentication();
		assertThat(authentication.getAuthorities())
			.filteredOn(authority -> authority.getAuthority().equals(FactorGrantedAuthority.OTT_AUTHORITY))
			.singleElement()
			.isInstanceOf(FactorGrantedAuthority.class);
		assertThat(authentication.getAuthorities()).extracting(authority -> authority.getAuthority())
			.contains(FactorGrantedAuthority.PASSWORD_AUTHORITY, "ROLE_MODERATOR");
	}

	@Test
	void refusesAWrongCodeAndSaysHowManyAttemptsRemain() {
		SignedIn signedIn = signIn(AccountRole.MODERATOR);
		requestCode(signedIn);

		MvcTestResult result = confirm(signedIn, wrong(sentCode()));

		assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("invalid-code");
		assertThat(result).bodyJson().extractingPath("$.remainingAttempts").isEqualTo(4);
		assertThat(support().currentSession(signedIn.session()))
			.bodyJson()
			.extractingPath("$.secondFactor")
			.isEqualTo(false);
	}

	@Test
	void refusesAnExpiredCode() {
		SignedIn signedIn = signIn(AccountRole.MODERATOR);
		requestCode(signedIn);
		clock.advance(Duration.ofMinutes(5));

		assertThat(confirm(signedIn, sentCode())).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("code-expired");
	}

	@Test
	void refusesAnAlreadyUsedCode() {
		SignedIn signedIn = signIn(AccountRole.MODERATOR);
		requestCode(signedIn);
		String code = sentCode();
		MvcTestResult first = confirm(signedIn, code);

		MvcTestResult second = support().post("/api/session/code/verification", "{\"code\":\"%s\"}".formatted(code),
				signedIn.session(), SignedInTestSupport.renewedCsrfCookie(first));

		assertThat(second).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("code-expired");
	}

	@Test
	void refusesTheEarlierCodeAfterANewOneIsSent() {
		SignedIn signedIn = signIn(AccountRole.MODERATOR);
		requestCode(signedIn);
		String earlier = sentCode();
		clock.advance(Duration.ofSeconds(60));
		requestCode(signedIn);

		assertThat(confirm(signedIn, earlier.equals(sentCode()) ? wrong(earlier) : earlier))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(confirm(signedIn, sentCode())).hasStatus(HttpStatus.OK);
	}

	@Test
	void refusesACodeFromAnotherSession() {
		SignedIn first = signIn(AccountRole.MODERATOR, false);
		requestCode(first);
		String code = sentCode();
		SignedIn second = signIn(AccountRole.MODERATOR, true);

		assertThat(confirm(second, code)).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("code-expired");
	}

	@Test
	void logsRefusalsWithoutTheCode(CapturedOutput output) {
		SignedIn signedIn = signIn(AccountRole.MODERATOR);
		requestCode(signedIn);
		String code = sentCode();
		String wrong = wrong(code);

		confirm(signedIn, wrong);

		assertThat(output).contains("Second-factor code refused for account").contains("wrong");
		assertThat(output.getAll()).doesNotContain(code).doesNotContain(wrong).doesNotContain(sophie);
	}

	@Test
	void doesNotSendACodeToAMember(CapturedOutput output) {
		SignedIn signedIn = signIn(AccountRole.MEMBER);

		assertThat(requestCode(signedIn)).hasStatus(HttpStatus.FORBIDDEN)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("second-factor-not-allowed");
		assertThat(events.stream(SecondFactorCodeRequested.class)).isEmpty();
		assertThat(output).contains("Second-factor code not allowed for account").contains("from 10.3.0." + test);
	}

	@Test
	void rejectsACodeThatIsNotSixDigitsWithoutCountingAnAttempt() {
		SignedIn signedIn = signIn(AccountRole.MODERATOR);
		requestCode(signedIn);

		assertThat(confirm(signedIn, "482 913")).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.doesNotHavePath("$.code");
		assertThat(confirm(signedIn, wrong(sentCode()))).bodyJson().extractingPath("$.remainingAttempts").isEqualTo(4);
	}

	@Test
	void throttlesCodeRequestsAndSaysWhenToRetry() {
		SignedIn signedIn = signIn(AccountRole.MODERATOR);
		requestCode(signedIn);
		clock.advance(Duration.ofSeconds(15));

		MvcTestResult result = requestCode(signedIn);

		assertThat(result).hasStatus(HttpStatus.TOO_MANY_REQUESTS).headers().hasValue(HttpHeaders.RETRY_AFTER, "45");
	}

	@Test
	void refusesCodeRoutesWithoutCsrfToken() {
		SignedIn signedIn = signIn(AccountRole.MODERATOR);

		assertThat(mvc.post().uri("/api/session/code").session(signedIn.session())).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(events.stream(SecondFactorCodeRequested.class)).isEmpty();
	}

	@Test
	void refusesCodeRoutesToAnAnonymousVisitor() {
		Cookie csrf = support().csrfCookie();

		assertThat(support().post("/api/session/code", "{}", new MockHttpSession(), csrf))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(support().post("/api/session/code/verification", "{\"code\":\"123456\"}", new MockHttpSession(),
				csrf))
			.hasStatus(HttpStatus.FORBIDDEN);
	}

	private SignedIn signIn(AccountRole role) {
		return signIn(role, false);
	}

	private SignedIn signIn(AccountRole role, boolean existing) {
		if (!existing) {
			support().createAccount("Sophie.code" + test, sophie, true, role);
		}
		MockHttpSession session = new MockHttpSession();
		MvcTestResult result = support().signIn(sophie, SignedInTestSupport.PASSWORD, session);
		assertThat(result).hasStatus(HttpStatus.OK);
		return new SignedIn(SignedInTestSupport.session(result), SignedInTestSupport.renewedCsrfCookie(result));
	}

	private MvcTestResult requestCode(SignedIn signedIn) {
		return support().post("/api/session/code", "{}", signedIn.session(), signedIn.csrf());
	}

	private MvcTestResult confirm(SignedIn signedIn, String code) {
		return support().post("/api/session/code/verification", "{\"code\":\"%s\"}".formatted(code),
				signedIn.session(), signedIn.csrf());
	}

	private String sentCode() {
		return events.stream(SecondFactorCodeRequested.class).reduce((first, second) -> second).orElseThrow().code();
	}

	private static String wrong(String code) {
		return code.equals("000000") ? "111111" : "000000";
	}

	private record SignedIn(MockHttpSession session, Cookie csrf) {
	}

}
