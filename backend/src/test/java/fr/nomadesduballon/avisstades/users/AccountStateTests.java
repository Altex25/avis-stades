package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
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
class AccountStateTests {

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

	private final String email = "state" + test + "@example.org";

	@AfterEach
	void deleteAccounts() {
		accounts.deleteAll();
		clock.advance(Duration.ofHours(2));
	}

	@Test
	void asksAgainForTheCodeAfterADemotionAndAPromotionInTheSameSession() {
		SignedIn moderator = support().confirmed(support().signedIn("State" + test, email, AccountRole.MODERATOR),
				events);
		changeRole(AccountRole.MEMBER);
		changeRole(AccountRole.MODERATOR);

		assertThat(get(MODERATION, moderator.session())).hasStatus(HttpStatus.UNAUTHORIZED)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("second-factor-required");
	}

	@Test
	void refusesADemotedModeratorOnTheNextRequest() {
		SignedIn moderator = confirmedModerator();
		changeRole(AccountRole.MEMBER);

		assertThat(get(MODERATION, moderator.session())).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void refusesADemotedModeratorOnAnEncodedPath() {
		SignedIn moderator = confirmedModerator();
		changeRole(AccountRole.MEMBER);

		assertThat(mvc.get().uri(URI.create("/%61pi/moderation/workspace")).session(moderator.session()).exchange())
			.hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void refusesADemotedAdminOnAnEncodedPath() {
		SignedIn admin = support().confirmed(support().signedIn("State" + test, email, AccountRole.ADMIN), events);
		changeRole(AccountRole.MEMBER);

		assertThat(mvc.get().uri(URI.create("/%61pi/admin/team")).session(admin.session()).exchange())
			.hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void asksAPromotedMemberForTheCode() {
		SignedIn member = support().signedIn("State" + test, email, AccountRole.MEMBER);
		changeRole(AccountRole.MODERATOR);

		assertSecondFactorRequired(get(MODERATION, member.session()));
	}

	@Test
	void asksAConfirmedModeratorPromotedToAdminForANewCode() {
		SignedIn moderator = confirmedModerator();
		changeRole(AccountRole.ADMIN);

		assertSecondFactorRequired(get(ADMINISTRATION, moderator.session()));
		assertSecondFactorRequired(get(MODERATION, moderator.session()));
	}

	@Test
	void describesTheNewRoleInTheSession() {
		SignedIn moderator = confirmedModerator();
		changeRole(AccountRole.ADMIN);

		MvcTestResult session = support().currentSession(moderator.session());

		assertThat(session).bodyJson().extractingPath("$.role").isEqualTo("ADMIN");
		assertThat(session).bodyJson().extractingPath("$.secondFactor").isEqualTo(false);
	}

	@Test
	void treatsADeletedAccountAsAVisitor() throws Exception {
		SignedIn moderator = confirmedModerator();
		accounts.deleteAll();

		MvcTestResult workspace = get(MODERATION, moderator.session());

		assertThat(workspace).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(workspace.getResponse().getContentAsString()).doesNotContain("second-factor-required");
		assertThat(support().currentSession(moderator.session())).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void aStaleContextSavedByAnEarlierRequestIsCorrectedOnTheNextOne() {
		SignedIn moderator = confirmedModerator();
		SecurityContext stale = SignedInTestSupport.securityContext(moderator.session());
		changeRole(AccountRole.MEMBER);
		assertThat(get(MODERATION, moderator.session())).hasStatus(HttpStatus.FORBIDDEN);

		moderator.session().setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, stale);

		assertThat(get(MODERATION, moderator.session())).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void anotherDeviceSignedInAfterThePromotionGetsTheRole() {
		support().signedIn("State" + test, email, AccountRole.MEMBER);
		changeRole(AccountRole.MODERATOR);

		MvcTestResult other = support().signIn(email, SignedInTestSupport.PASSWORD, new MockHttpSession());

		assertThat(other).bodyJson().extractingPath("$.role").isEqualTo("MODERATOR");
		assertSecondFactorRequired(get(MODERATION, SignedInTestSupport.session(other)));
	}

	@Test
	void renewsTheSessionIdentifierWhenTheNewCodeIsConfirmed() {
		SignedIn member = support().signedIn("State" + test, email, AccountRole.MEMBER);
		changeRole(AccountRole.MODERATOR);
		clock.advance(Duration.ofMinutes(1));
		String before = member.session().getId();

		SignedIn confirmed = support().confirmed(member, events);

		assertThat(confirmed.session().getId()).isNotEqualTo(before);
		assertThat(get(MODERATION, confirmed.session())).hasStatus(HttpStatus.OK);
		clock.advance(Duration.ofMinutes(2));
		assertThat(support().post("/api/session/code", "{}", confirmed.session(), confirmed.csrf()))
			.hasStatus(HttpStatus.ACCEPTED);
	}

	private SignedIn confirmedModerator() {
		return support().confirmed(support().signedIn("State" + test, email, AccountRole.MODERATOR), events);
	}

	private static void assertSecondFactorRequired(MvcTestResult result) {
		assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("second-factor-required");
	}

	private void changeRole(AccountRole role) {
		clock.advance(Duration.ofMinutes(1));
		Account account = accounts.findByNormalizedEmail(email).orElseThrow();
		account.changeRole(role, clock.instant());
		accounts.save(account);
	}

	private MvcTestResult get(String uri, MockHttpSession session) {
		return mvc.get().uri(uri).session(session).exchange();
	}

	private SignedInTestSupport support() {
		return new SignedInTestSupport(mvc, accounts, passwordEncoder, clock, "10.5.0." + test);
	}

}
