package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import fr.nomadesduballon.avisstades.MutableClock;
import fr.nomadesduballon.avisstades.TestcontainersConfiguration;

@Import({ TestcontainersConfiguration.class, AccountRegistrationTests.Clocks.class })
@SpringBootTest
@AutoConfigureMockMvc
@RecordApplicationEvents
class SessionTests {

	private static final AtomicInteger SEQUENCE = new AtomicInteger();

	private static final String PASSWORD = "Tribune-Nord7";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	AccountRepository accounts;

	@Autowired
	PasswordEncoder passwordEncoder;

	@Autowired
	MutableClock clock;

	@MockitoBean
	JavaMailSender mailSender;

	private final int test = SEQUENCE.incrementAndGet();

	private final String client = "10.1.0." + test;

	private final String julien = "julien.session" + test + "@example.org";

	private final String pseudo = "Julien.session" + test;

	@AfterEach
	void deleteAccounts() {
		accounts.deleteAll();
	}

	@Test
	void signsAVerifiedAccountInAndKeepsItSignedIn() {
		createAccount(julien, true);

		MvcTestResult result = signIn(julien, PASSWORD, new MockHttpSession());

		assertThat(result).hasStatus(HttpStatus.OK).bodyJson().extractingPath("$.pseudo").isEqualTo(pseudo);
		assertThat(currentSession(session(result))).hasStatus(HttpStatus.OK)
			.bodyJson()
			.extractingPath("$.pseudo")
			.isEqualTo(pseudo);
	}

	@Test
	void givesTheSameAnswerForAWrongPasswordAndAnUnknownAddress() throws Exception {
		createAccount(julien, true);

		MvcTestResult wrongPassword = signIn(julien, "Tribune-Sud7", new MockHttpSession());
		MvcTestResult unknownAddress = signIn("personne" + test + "@example.org", PASSWORD, new MockHttpSession());

		assertThat(wrongPassword).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(unknownAddress).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(wrongPassword.getResponse().getContentAsString())
			.isEqualTo(unknownAddress.getResponse().getContentAsString());
	}

	@Test
	void givesAnUnverifiedAccountWithAWrongPasswordTheSameAnswerAsAnUnknownAddress() throws Exception {
		createAccount(julien, false);

		MvcTestResult unverified = signIn(julien, "Tribune-Sud7", new MockHttpSession());
		MvcTestResult unknownAddress = signIn("personne" + test + "@example.org", "Tribune-Sud7",
				new MockHttpSession());

		assertThat(unverified).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(unverified.getResponse().getContentAsString())
			.isEqualTo(unknownAddress.getResponse().getContentAsString());
	}

	@Test
	void refusesAnUnverifiedAccountWithTheRightPasswordWithoutSession() {
		createAccount(julien, false);
		MockHttpSession session = new MockHttpSession();

		MvcTestResult result = signIn(julien, PASSWORD, session);

		assertThat(result).hasStatus(HttpStatus.FORBIDDEN)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("email-not-verified");
		assertThat(currentSession(session)).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void changesTheSessionIdentifierAndTheCsrfTokenOnSignIn() {
		createAccount(julien, true);
		MockHttpSession session = new MockHttpSession();
		String identifierBefore = session.getId();
		Cookie csrfBefore = csrfCookie();

		MvcTestResult result = signIn(julien, PASSWORD, session, csrfBefore);

		assertThat(result).hasStatus(HttpStatus.OK);
		assertThat(session(result).getId()).isNotEqualTo(identifierBefore);
		assertThat(Arrays.stream(result.getResponse().getCookies())
			.filter(cookie -> cookie.getName().equals("XSRF-TOKEN"))
			.reduce((first, second) -> second)
			.orElseThrow()
			.getValue()).isNotBlank().isNotEqualTo(csrfBefore.getValue());
	}

	@Test
	void findsTheAccountWhateverTheCaseOfTheAddress() {
		createAccount(julien, true);

		assertThat(signIn(julien.toUpperCase(), PASSWORD, new MockHttpSession()))
			.hasStatus(HttpStatus.OK);
	}

	@Test
	void doesNotTreatAnAddressWithLookAlikeLettersAsTheSameAccount() {
		createAccount(julien, true);

		assertThat(signIn(julien.replaceFirst("i", "ı"), PASSWORD, new MockHttpSession()))
			.hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(signIn(julien.replaceFirst("s", "ſ"), PASSWORD, new MockHttpSession()))
			.hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	void refusesASignInWithoutCsrfToken() {
		createAccount(julien, true);
		MockHttpSession session = new MockHttpSession();

		assertThat(mvc.post()
			.uri("/api/session")
			.session(session)
			.contentType(MediaType.APPLICATION_JSON)
			.content(credentials(julien, PASSWORD))).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(currentSession(session)).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void rejectsAnInvalidBodyWithoutCheckingAnyPassword() {
		assertThat(signIn("", PASSWORD, new MockHttpSession())).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(signIn(julien, "x".repeat(129), new MockHttpSession())).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void answersNoContentWhenNobodyIsSignedIn() {
		assertThat(currentSession(new MockHttpSession())).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void slowsDownTheSixthAttemptAfterFiveFailuresAndSaysWhenToRetry() {
		createAccount(julien, true);

		for (int failure = 1; failure <= 5; failure++) {
			assertThat(signIn(julien, "Tribune-Sud7", new MockHttpSession())).hasStatus(HttpStatus.UNAUTHORIZED);
		}

		assertThat(signIn(julien, "Tribune-Sud7", new MockHttpSession())).hasStatus(HttpStatus.TOO_MANY_REQUESTS)
			.hasHeader("Retry-After", "30");
	}

	@Test
	void doesNotCheckThePasswordWhileSlowedDown() {
		createAccount(julien, true);
		failFiveTimes(julien);

		assertThat(signIn(julien, PASSWORD, new MockHttpSession())).hasStatus(HttpStatus.TOO_MANY_REQUESTS);

		clock.advance(Duration.ofSeconds(30));
		assertThat(signIn(julien, PASSWORD, new MockHttpSession())).hasStatus(HttpStatus.OK);
	}

	@Test
	void slowsDownAnUnknownAddressExactlyLikeAKnownOne() throws Exception {
		createAccount(julien, true);
		String unknown = "personne" + test + "@example.org";
		failFiveTimes(julien);
		failFiveTimes(unknown);

		MvcTestResult known = signIn(julien, "Tribune-Sud7", new MockHttpSession());
		MvcTestResult unknownResult = signIn(unknown, "Tribune-Sud7", new MockHttpSession());

		assertThat(known).hasStatus(HttpStatus.TOO_MANY_REQUESTS).hasHeader("Retry-After", "30");
		assertThat(unknownResult).hasStatus(HttpStatus.TOO_MANY_REQUESTS).hasHeader("Retry-After", "30");
		assertThat(known.getResponse().getContentAsString())
			.isEqualTo(unknownResult.getResponse().getContentAsString());
	}

	@Test
	void countsFailuresWhateverTheCaseOfTheAddress() {
		createAccount(julien, true);

		for (int failure = 1; failure <= 5; failure++) {
			String typed = failure % 2 == 0 ? julien.toUpperCase(Locale.ROOT) : julien;
			assertThat(signIn(typed, "Tribune-Sud7", new MockHttpSession())).hasStatus(HttpStatus.UNAUTHORIZED);
		}

		assertThat(signIn(julien.toUpperCase(Locale.ROOT), PASSWORD, new MockHttpSession()))
			.hasStatus(HttpStatus.TOO_MANY_REQUESTS);
	}

	@Test
	void resetsTheFailuresAfterASuccessfulSignIn() {
		createAccount(julien, true);
		for (int failure = 1; failure <= 4; failure++) {
			signIn(julien, "Tribune-Sud7", new MockHttpSession());
		}

		assertThat(signIn(julien, PASSWORD, new MockHttpSession())).hasStatus(HttpStatus.OK);

		assertThat(signIn(julien, "Tribune-Sud7", new MockHttpSession())).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(signIn(julien, "Tribune-Sud7", new MockHttpSession())).hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void logsFailuresWithoutTheAddressOrThePassword(CapturedOutput output) throws Exception {
		createAccount(julien, true);

		failFiveTimes(julien);
		signIn(julien, "Tribune-Sud7", new MockHttpSession());

		String fingerprint = HexFormat.of()
			.formatHex(MessageDigest.getInstance("SHA-256").digest(julien.getBytes(StandardCharsets.UTF_8)))
			.substring(0, 12);
		assertThat(output).contains("Sign-in failed for address " + fingerprint + " from " + client)
			.contains("Sign-in throttled for address " + fingerprint + " from " + client + ", retry in 30s")
			.doesNotContain(julien)
			.doesNotContain("Tribune-Sud7");
	}

	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void signsOutByInvalidatingTheSessionAndDeletingItsCookie(CapturedOutput output) {
		createAccount(julien, true);
		MvcTestResult signedIn = signIn(julien, PASSWORD, new MockHttpSession());
		MockHttpSession session = session(signedIn);

		MvcTestResult result = signOut(session, renewedCsrfCookie(signedIn));

		assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(result.getResponse().getCookie("JSESSIONID")).isNotNull()
			.satisfies(cookie -> assertThat(cookie.getMaxAge()).isZero());
		assertThat(session.isInvalid()).isTrue();
		assertThat(currentSession(session)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(output).contains("Signed out account " + accounts.findByNormalizedEmail(julien).orElseThrow().getId());
	}

	@Test
	void refusesASignOutWithoutCsrfToken() {
		createAccount(julien, true);
		MockHttpSession session = session(signIn(julien, PASSWORD, new MockHttpSession()));

		assertThat(mvc.post().uri("/api/session/logout").session(session)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(currentSession(session)).hasStatus(HttpStatus.OK);
	}

	private MvcTestResult signOut(MockHttpSession session, Cookie csrf) {
		return mvc.post()
			.uri("/api/session/logout")
			.with(request -> {
				request.setRequestedSessionId(session.getId());
				return request;
			})
			.session(session)
			.cookie(csrf)
			.header("X-XSRF-TOKEN", csrf.getValue())
			.exchange();
	}

	private static Cookie renewedCsrfCookie(MvcTestResult result) {
		return Arrays.stream(result.getResponse().getCookies())
			.filter(cookie -> cookie.getName().equals("XSRF-TOKEN"))
			.reduce((first, second) -> second)
			.orElseThrow();
	}

	private void failFiveTimes(String email) {
		for (int failure = 1; failure <= 5; failure++) {
			signIn(email, "Tribune-Sud7", new MockHttpSession());
		}
	}

	private void createAccount(String email, boolean verified) {
		Account account = Account.register(pseudo, email, passwordEncoder.encode(PASSWORD), "2026-12-01",
				clock.instant());
		if (verified) {
			account.verify(clock.instant());
		}
		accounts.save(account);
	}

	private MvcTestResult signIn(String email, String password, MockHttpSession session) {
		return signIn(email, password, session, csrfCookie());
	}

	private MvcTestResult signIn(String email, String password, MockHttpSession session, Cookie csrf) {
		return mvc.post()
			.uri("/api/session")
			.with(request -> {
				request.setRemoteAddr(client);
				request.setRequestedSessionId(session.getId());
				return request;
			})
			.session(session)
			.cookie(csrf)
			.header("X-XSRF-TOKEN", csrf.getValue())
			.contentType(MediaType.APPLICATION_JSON)
			.content(credentials(email, password))
			.exchange();
	}

	private MvcTestResult currentSession(MockHttpSession session) {
		return mvc.get().uri("/api/session").session(session).exchange();
	}

	private Cookie csrfCookie() {
		return mvc.get().uri("/").exchange().getResponse().getCookie("XSRF-TOKEN");
	}

	private static MockHttpSession session(MvcTestResult result) {
		return (MockHttpSession) result.getRequest().getSession(false);
	}

	private static String credentials(String email, String password) {
		return "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password);
	}

}
