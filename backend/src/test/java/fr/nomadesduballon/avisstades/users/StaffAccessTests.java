package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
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
import fr.nomadesduballon.avisstades.users.SignedInTestSupport.SignedIn;

@Import({ TestcontainersConfiguration.class, AccountRegistrationTests.Clocks.class })
@SpringBootTest
@AutoConfigureMockMvc
@RecordApplicationEvents
@ExtendWith(OutputCaptureExtension.class)
class StaffAccessTests {

	private static final AtomicInteger SEQUENCE = new AtomicInteger();

	private static final String MODERATION = "/api/moderation/workspace";

	private static final String ADMINISTRATION = "/api/admin/team";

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

	@ParameterizedTest
	@ValueSource(strings = { "queue", "reviews/00000000-0000-4000-9000-000000000001", "decisions" })
	void keepsReportsForAConfirmedTeam(String path) {
		String uri = "/api/moderation/" + path;

		assertThat(mvc.get().uri(uri)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(uri, signIn(AccountRole.MEMBER).session())).hasStatus(HttpStatus.FORBIDDEN);
		accounts.deleteAll();
		assertThat(get(uri, signIn(AccountRole.MODERATOR).session())).hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	void keepsDecisionsForAConfirmedTeam() {
		String uri = "/api/moderation/reviews/00000000-0000-4000-9000-000000000001/decisions";
		SignedIn member = signIn(AccountRole.MEMBER);
		assertThat(support().post(uri, "{}", member.session(), member.csrf())).hasStatus(HttpStatus.FORBIDDEN);
		accounts.deleteAll();
		SignedIn moderator = signIn(AccountRole.MODERATOR);
		assertThat(support().post(uri, "{}", moderator.session(), moderator.csrf()))
			.hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@ParameterizedTest
	@CsvSource({ "GET, stadiums", "GET, stadiums/san-siro", "PUT, stadiums/san-siro/photo",
			"DELETE, stadiums/san-siro/photo" })
	void keepsStadiumsForConfirmedAdministrators(HttpMethod method, String path) {
		String uri = "/api/admin/" + path;

		assertThat(send(method, uri, null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(method, uri, signIn(AccountRole.MEMBER))).hasStatus(HttpStatus.FORBIDDEN);
		accounts.deleteAll();
		assertThat(send(method, uri, signIn(AccountRole.MODERATOR))).hasStatus(HttpStatus.FORBIDDEN);
		accounts.deleteAll();
		assertThat(send(method, uri, signIn(AccountRole.ADMIN))).hasStatus(HttpStatus.UNAUTHORIZED)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("second-factor-required");
	}

	private MvcTestResult send(HttpMethod method, String uri, SignedIn signedIn) {
		Cookie csrf = signedIn == null ? support().csrfCookie() : signedIn.csrf();
		MockHttpSession session = signedIn == null ? new MockHttpSession() : signedIn.session();
		return mvc.method(method)
			.uri(uri)
			.with(request -> {
				request.setRequestedSessionId(session.getId());
				return request;
			})
			.session(session)
			.cookie(csrf)
			.header("X-XSRF-TOKEN", csrf.getValue())
			.exchange();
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
		return support().confirmed(signIn(role), events).session();
	}

	private SignedIn signIn(AccountRole role) {
		return support().signedIn("Staff" + test, email, role);
	}

	private SignedInTestSupport support() {
		return new SignedInTestSupport(mvc, accounts, passwordEncoder, clock, "10.4.0." + test);
	}

}
