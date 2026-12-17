package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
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
class AdminAccountsTests {

	private static final AtomicInteger SEQUENCE = new AtomicInteger();

	@Autowired
	MockMvcTester mvc;

	@Autowired
	AccountRepository accounts;

	@Autowired
	RoleChangeRepository roleChanges;

	@Autowired
	AccountRoles accountRoles;

	@Autowired
	PasswordEncoder passwordEncoder;

	@Autowired
	MutableClock clock;

	@Autowired
	ApplicationEvents events;

	@MockitoBean
	JavaMailSender mailSender;

	private final int test = SEQUENCE.incrementAndGet();

	@AfterEach
	void deleteAccounts() {
		roleChanges.deleteAll();
		accounts.deleteAll();
		clock.advance(Duration.ofHours(2));
	}

	@Test
	void findsAnAccountByItsExactAddress() {
		SignedIn admin = confirmedAdmin();
		Account target = account("Target", AccountRole.MEMBER);

		MvcTestResult result = search(admin, "  TARGET" + test + "@Example.org ");

		assertThat(result).hasStatus(HttpStatus.OK);
		assertThat(result).bodyJson().extractingPath("$[*].id").asArray().containsExactly(target.getId().toString());
	}

	@Test
	void findsNothingWithAPartialAddress() {
		SignedIn admin = confirmedAdmin();
		account("Target", AccountRole.MEMBER);

		assertThat(search(admin, "@example.org")).bodyJson().extractingPath("$").asArray().isEmpty();
		assertThat(search(admin, "target" + test + "@example")).bodyJson().extractingPath("$").asArray().isEmpty();
	}

	@Test
	void findsAccountsWhosePseudoStartsWithTheQuery() {
		SignedIn admin = confirmedAdmin();
		for (int number = 10; number < 32; number++) {
			account("Tribune" + number + "x", AccountRole.MEMBER);
		}
		account("AutreTribune", AccountRole.MEMBER);

		MvcTestResult result = search(admin, "tRIBUNE");

		assertThat(result).bodyJson().extractingPath("$").asArray().hasSize(20);
		assertThat(result).bodyJson()
			.extractingPath("$[0].pseudo")
			.isEqualTo("Tribune10x" + test);
	}

	@Test
	void takesPercentAndUnderscoreLiterally() {
		SignedIn admin = confirmedAdmin();
		account("50%Nord", AccountRole.MEMBER);
		account("50xNord", AccountRole.MEMBER);
		account("Kop_Sud", AccountRole.MEMBER);
		account("KopxSud", AccountRole.MEMBER);

		assertThat(search(admin, "50%")).bodyJson()
			.extractingPath("$[*].pseudo")
			.asArray()
			.containsExactly("50%Nord" + test);
		assertThat(search(admin, "Kop_")).bodyJson()
			.extractingPath("$[*].pseudo")
			.asArray()
			.containsExactly("Kop_Sud" + test);
	}

	@Test
	void refusesAnEmptyQuery() {
		SignedIn admin = confirmedAdmin();

		assertThat(search(admin, "   ")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(mvc.get().uri("/api/admin/accounts").session(admin.session())).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void neverShowsAnUnverifiedAccount() {
		SignedIn admin = confirmedAdmin();
		Account hidden = support().createAccount("Hidden" + test, "hidden" + test + "@example.org", false,
				AccountRole.MEMBER);

		assertThat(search(admin, "Hidden")).bodyJson().extractingPath("$").asArray().isEmpty();
		assertThat(search(admin, "hidden" + test + "@example.org")).bodyJson().extractingPath("$").asArray().isEmpty();
		assertThat(mvc.get().uri("/api/admin/accounts/{id}", hidden.getId()).session(admin.session()))
			.hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void describesOneAccount() {
		SignedIn admin = confirmedAdmin();
		Account target = account("Target", AccountRole.MODERATOR);

		MvcTestResult result = mvc.get().uri("/api/admin/accounts/{id}", target.getId()).session(admin.session())
			.exchange();

		assertThat(result).bodyJson().extractingPath("$.pseudo").isEqualTo("Target" + test);
		assertThat(result).bodyJson().extractingPath("$.role").isEqualTo("MODERATOR");
		assertThat(result).bodyJson().extractingPath("$.maskedEmail").isEqualTo("t•••@example.org");
		assertThat(mvc.get().uri("/api/admin/accounts/{id}", UUID.randomUUID()).session(admin.session()))
			.hasStatus(HttpStatus.NOT_FOUND)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("account-not-found");
	}

	@Test
	void masksTheAddressEverywhere() throws Exception {
		SignedIn admin = confirmedAdmin();
		Account target = account("Target", AccountRole.MODERATOR);

		for (MvcTestResult result : List.of(search(admin, "Target"), search(admin, target.getEmail()),
				mvc.get().uri("/api/admin/accounts/{id}", target.getId()).session(admin.session()).exchange(),
				mvc.get().uri("/api/admin/team").session(admin.session()).exchange())) {
			assertThat(result).hasStatus(HttpStatus.OK);
			assertThat(result.getResponse().getContentAsString()).doesNotContain(target.getEmail())
				.doesNotContain(adminEmail());
		}
	}

	@Test
	void listsTheTeamAdminsFirst() {
		SignedIn admin = confirmedAdmin();
		account("Bmod", AccountRole.MODERATOR);
		account("Amod", AccountRole.MODERATOR);
		account("Member", AccountRole.MEMBER);

		MvcTestResult result = mvc.get().uri("/api/admin/team").session(admin.session()).exchange();

		assertThat(result).bodyJson()
			.extractingPath("$[*].pseudo")
			.asArray()
			.containsExactly("Karim" + test, "Amod" + test, "Bmod" + test);
	}

	@Test
	void listsTheTenLatestChangesWithPseudos() {
		SignedIn admin = confirmedAdmin();
		UUID author = accounts.findByNormalizedEmail(adminEmail()).orElseThrow().getId();
		Account target = account("Target", AccountRole.MEMBER);
		Account gone = account("Gone", AccountRole.MEMBER);
		accountRoles.change(gone.getId(), AccountRole.MODERATOR, author);
		for (int change = 0; change < 10; change++) {
			clock.advance(Duration.ofMinutes(1));
			accountRoles.change(target.getId(), change % 2 == 0 ? AccountRole.MODERATOR : AccountRole.MEMBER, author);
		}
		clock.advance(Duration.ofMinutes(1));
		accountRoles.change(gone.getId(), AccountRole.MEMBER, author);
		accounts.delete(accounts.findById(gone.getId()).orElseThrow());

		MvcTestResult result = mvc.get().uri("/api/admin/role-changes").session(admin.session()).exchange();

		assertThat(result).bodyJson().extractingPath("$").asArray().hasSize(10);
		assertThat(result).bodyJson().extractingPath("$[0].accountPseudo").isNull();
		assertThat(result).bodyJson().extractingPath("$[0].authorPseudo").isEqualTo("Karim" + test);
		assertThat(result).bodyJson().extractingPath("$[0].previousRole").isEqualTo("MODERATOR");
		assertThat(result).bodyJson().extractingPath("$[0].newRole").isEqualTo("MEMBER");
		assertThat(result).bodyJson().extractingPath("$[1].accountPseudo").isEqualTo("Target" + test);
	}

	@Test
	void refusesEveryAdminRouteToMembersModeratorsAndUnconfirmedAdmins() throws Exception {
		Account target = account("Target", AccountRole.MEMBER);
		String[] routes = { "/api/admin/accounts?query=Target", "/api/admin/accounts/" + target.getId(),
				"/api/admin/team", "/api/admin/role-changes" };
		SignedIn member = support().signedIn("Member" + test, "member" + test + "@example.org", AccountRole.MEMBER);
		SignedIn moderator = support().confirmed(
				support().signedIn("Moderator" + test, "moderator" + test + "@example.org", AccountRole.MODERATOR),
				events);
		SignedIn unconfirmed = support().signedIn("Karim" + test, adminEmail(), AccountRole.ADMIN);

		for (String route : routes) {
			assertThat(mvc.get().uri(route).session(member.session())).hasStatus(HttpStatus.FORBIDDEN);
			assertThat(mvc.get().uri(route).session(moderator.session())).hasStatus(HttpStatus.FORBIDDEN);
			assertThat(mvc.get().uri(route).session(unconfirmed.session())).hasStatus(HttpStatus.UNAUTHORIZED)
				.bodyJson()
				.extractingPath("$.code")
				.isEqualTo("second-factor-required");
			assertThat(mvc.get().uri(route).session(new MockHttpSession())).hasStatus(HttpStatus.FORBIDDEN);
		}
		String role = "/api/admin/accounts/" + target.getId() + "/role";
		assertThat(support().put(role, "{\"role\":\"ADMIN\"}", member.session(), member.csrf()))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(support().put(role, "{\"role\":\"ADMIN\"}", moderator.session(), moderator.csrf()))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(support().put(role, "{\"role\":\"ADMIN\"}", unconfirmed.session(), unconfirmed.csrf()))
			.hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(accounts.findById(target.getId()).orElseThrow().getRole()).isEqualTo(AccountRole.MEMBER);
	}

	private MvcTestResult search(SignedIn admin, String query) {
		return mvc.get().uri("/api/admin/accounts").param("query", query).session(admin.session()).exchange();
	}

	private SignedIn confirmedAdmin() {
		return support().confirmed(support().signedIn("Karim" + test, adminEmail(), AccountRole.ADMIN), events);
	}

	private Account account(String pseudo, AccountRole role) {
		return support().createAccount(pseudo + test, pseudo.toLowerCase().replaceAll("[^a-z0-9]", "") + test
				+ "@example.org", true, role);
	}

	private String adminEmail() {
		return "karim" + test + "@example.org";
	}

	private SignedInTestSupport support() {
		return new SignedInTestSupport(mvc, accounts, passwordEncoder, clock, "10.8.0." + test);
	}

}
