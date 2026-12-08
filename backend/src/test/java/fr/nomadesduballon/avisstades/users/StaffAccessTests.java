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
import org.springframework.http.HttpStatus;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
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
class StaffAccessTests {

	private static final AtomicInteger SEQUENCE = new AtomicInteger();

	private static final String MODERATION = "/api/moderation/workspace";

	private static final String ADMINISTRATION = "/api/admin/workspace";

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

	private final String email = "staff" + test + "@example.org";

	@AfterEach
	void deleteAccounts() {
		accounts.deleteAll();
		clock.advance(Duration.ofHours(2));
	}

	@Test
	void asksAModeratorWithoutCodeForTheSecondFactor() {
		MockHttpSession session = signIn(AccountRole.MODERATOR).session();

		assertThat(get(MODERATION, session)).hasStatus(HttpStatus.UNAUTHORIZED)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("second-factor-required");
	}

	@Test
	void refusesTheAdminWorkspaceToAModeratorWithoutAskingForACode() {
		MockHttpSession session = signIn(AccountRole.MODERATOR).session();

		assertThat(get(ADMINISTRATION, session)).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void asksAnAdminWithoutCodeForTheSecondFactor() {
		MockHttpSession session = signIn(AccountRole.ADMIN).session();

		assertThat(get(ADMINISTRATION, session)).hasStatus(HttpStatus.UNAUTHORIZED)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("second-factor-required");
	}

	@Test
	void opensTheModerationWorkspaceOnceTheCodeIsConfirmed() {
		MockHttpSession session = confirmedSession(AccountRole.MODERATOR);

		assertThat(get(MODERATION, session)).hasStatus(HttpStatus.OK);
	}

	@Test
	void opensTheAdminWorkspaceToAConfirmedAdmin() {
		MockHttpSession session = confirmedSession(AccountRole.ADMIN);

		assertThat(get(ADMINISTRATION, session)).hasStatus(HttpStatus.OK);
	}

	@Test
	void opensTheModerationWorkspaceToAConfirmedAdmin() {
		MockHttpSession session = confirmedSession(AccountRole.ADMIN);

		assertThat(get(MODERATION, session)).hasStatus(HttpStatus.OK);
	}

	@Test
	void refusesTheAdminWorkspaceToAConfirmedModerator() {
		MockHttpSession session = confirmedSession(AccountRole.MODERATOR);

		assertThat(get(ADMINISTRATION, session)).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void refusesAMemberWithoutAskingForACode() throws Exception {
		MockHttpSession session = signIn(AccountRole.MEMBER).session();

		for (String uri : new String[] { MODERATION, ADMINISTRATION }) {
			MvcTestResult result = get(uri, session);
			assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
			assertThat(result.getResponse().getContentAsString()).doesNotContain("second-factor-required");
		}
	}

	@Test
	void refusesAnAnonymousVisitorAsBefore() {
		assertThat(get(MODERATION, new MockHttpSession())).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(ADMINISTRATION, new MockHttpSession())).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void logsTheMissingSecondFactor(CapturedOutput output) {
		MockHttpSession session = signIn(AccountRole.MODERATOR).session();

		get(MODERATION, session);

		assertThat(output).contains("Second factor required for account").contains(MODERATION).contains("from 127.0.0.1");
	}

	private MvcTestResult get(String uri, MockHttpSession session) {
		return mvc.get().uri(uri).session(session).exchange();
	}

	private MockHttpSession confirmedSession(AccountRole role) {
		SignedIn signedIn = signIn(role);
		MvcTestResult sent = support().post("/api/session/code", "{}", signedIn.session(), signedIn.csrf());
		assertThat(sent).hasStatus(HttpStatus.ACCEPTED);
		String code = events.stream(SecondFactorCodeRequested.class)
			.reduce((first, second) -> second)
			.orElseThrow()
			.code();
		MvcTestResult confirmed = support().post("/api/session/code/verification",
				"{\"code\":\"%s\"}".formatted(code), signedIn.session(), signedIn.csrf());
		assertThat(confirmed).hasStatus(HttpStatus.OK);
		return SignedInTestSupport.session(confirmed);
	}

	private SignedIn signIn(AccountRole role) {
		support().createAccount("Staff" + test, email, true, role);
		MvcTestResult result = support().signIn(email, SignedInTestSupport.PASSWORD, new MockHttpSession());
		assertThat(result).hasStatus(HttpStatus.OK);
		return new SignedIn(SignedInTestSupport.session(result), SignedInTestSupport.renewedCsrfCookie(result));
	}

	private SignedInTestSupport support() {
		return new SignedInTestSupport(mvc, accounts, passwordEncoder, clock, "10.4.0." + test);
	}

	private record SignedIn(MockHttpSession session, Cookie csrf) {
	}

}
