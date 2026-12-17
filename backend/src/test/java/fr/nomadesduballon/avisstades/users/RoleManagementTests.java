package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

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
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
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
class RoleManagementTests {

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
	void promotesAMemberToModerator() {
		SignedIn admin = confirmedAdmin();
		Account target = account("Target", AccountRole.MEMBER);

		MvcTestResult result = changeRole(admin, target.getId(), "MODERATOR");

		assertThat(result).hasStatus(HttpStatus.OK);
		assertThat(result).bodyJson().extractingPath("$.role").isEqualTo("MODERATOR");
		assertThat(result).bodyJson().extractingPath("$.maskedEmail").isEqualTo("t•••@example.org");
		Account stored = accounts.findById(target.getId()).orElseThrow();
		assertThat(stored.getRole()).isEqualTo(AccountRole.MODERATOR);
		assertThat(stored.getRoleChangedAt()).isEqualTo(clock.instant());
	}

	@Test
	void demotesAModeratorToMember() {
		SignedIn admin = confirmedAdmin();
		Account target = account("Target", AccountRole.MODERATOR);

		assertThat(changeRole(admin, target.getId(), "MEMBER")).hasStatus(HttpStatus.OK);

		assertThat(accounts.findById(target.getId()).orElseThrow().getRole()).isEqualTo(AccountRole.MEMBER);
	}

	@Test
	void refusesACodeRequestedBeforeTheChange() {
		Account admin = account("Admin", AccountRole.ADMIN);
		SignedIn moderator = support().signedIn("Mod" + test, "mod" + test + "@example.org", AccountRole.MODERATOR);
		assertThat(support().post("/api/session/code", "{}", moderator.session(), moderator.csrf()))
			.hasStatus(HttpStatus.ACCEPTED);
		String code = events.stream(SecondFactorCodeRequested.class).reduce((first, second) -> second).orElseThrow().code();
		UUID moderatorId = accounts.findByNormalizedEmail("mod" + test + "@example.org").orElseThrow().getId();
		accountRoles.change(moderatorId, AccountRole.ADMIN, admin.getId());

		MvcTestResult verification = support().post("/api/session/code/verification",
				"{\"code\":\"%s\"}".formatted(code), moderator.session(), moderator.csrf());

		assertThat(verification).hasStatus4xxClientError();
		assertThat(support().currentSession(moderator.session())).bodyJson()
			.extractingPath("$.secondFactor")
			.isEqualTo(false);
	}

	@Test
	void doesNothingWhenTheRoleIsTheSame() {
		SignedIn admin = confirmedAdmin();
		Account target = account("Target", AccountRole.MODERATOR);

		assertThat(changeRole(admin, target.getId(), "MODERATOR")).hasStatus(HttpStatus.OK);

		assertThat(roleChanges.count()).isZero();
		assertThat(events.stream(AccountRoleChanged.class)).isEmpty();
		assertThat(accounts.findById(target.getId()).orElseThrow().getRoleChangedAt())
			.isEqualTo(target.getRoleChangedAt());
	}

	@Test
	void refusesToDemoteTheLastAdmin(CapturedOutput output) {
		SignedIn admin = confirmedAdmin();
		UUID self = accounts.findByNormalizedEmail(adminEmail()).orElseThrow().getId();

		MvcTestResult result = changeRole(admin, self, "MEMBER");

		assertThat(result).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("last-admin");
		assertThat(accounts.findById(self).orElseThrow().getRole()).isEqualTo(AccountRole.ADMIN);
		assertThat(roleChanges.count()).isZero();
		assertThat(output).contains("Last administrator kept for account " + self);
	}

	@Test
	void letsAnAdminDemoteThemselvesWhenAnotherAdminRemains() {
		SignedIn admin = confirmedAdmin();
		account("Other", AccountRole.ADMIN);
		UUID self = accounts.findByNormalizedEmail(adminEmail()).orElseThrow().getId();

		assertThat(changeRole(admin, self, "MEMBER")).hasStatus(HttpStatus.OK);

		assertThat(mvc.get().uri("/api/admin/team").session(admin.session())).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void refusesOneOfTwoAdminsDemotingEachOtherAtOnce() throws Exception {
		Account first = account("First", AccountRole.ADMIN);
		Account second = account("Second", AccountRole.ADMIN);
		CountDownLatch start = new CountDownLatch(1);
		List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());
		ExecutorService executor = Executors.newFixedThreadPool(2);
		for (UUID[] change : List.of(new UUID[] { second.getId(), first.getId() },
				new UUID[] { first.getId(), second.getId() })) {
			executor.submit(() -> {
				try {
					start.await();
					accountRoles.change(change[0], AccountRole.MEMBER, change[1]);
				}
				catch (Throwable failure) {
					failures.add(failure);
				}
			});
		}
		start.countDown();
		executor.shutdown();
		assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

		assertThat(failures).singleElement().isInstanceOf(LastAdminException.class);
		assertThat(accounts.findAll().stream().filter(account -> account.getRole() == AccountRole.ADMIN)).hasSize(1);
	}

	@Test
	void logsTheChangeInTheSameTransaction() {
		SignedIn admin = confirmedAdmin();
		UUID author = accounts.findByNormalizedEmail(adminEmail()).orElseThrow().getId();
		Account target = account("Target", AccountRole.MEMBER);

		changeRole(admin, target.getId(), "MODERATOR");

		assertThat(roleChanges.findAll()).singleElement().satisfies(change -> {
			assertThat(change.getAccountId()).isEqualTo(target.getId());
			assertThat(change.getAuthorId()).isEqualTo(author);
			assertThat(change.getPreviousRole()).isEqualTo(AccountRole.MEMBER);
			assertThat(change.getNewRole()).isEqualTo(AccountRole.MODERATOR);
			assertThat(change.getChangedAt()).isEqualTo(clock.instant());
		});
	}

	@Test
	void publishesAccountRoleChanged() {
		SignedIn admin = confirmedAdmin();
		Account target = account("Target", AccountRole.MEMBER);

		changeRole(admin, target.getId(), "ADMIN");

		assertThat(events.stream(AccountRoleChanged.class)).singleElement()
			.isEqualTo(new AccountRoleChanged(target.getId(), target.getPseudo(), target.getEmail(), "MEMBER", "ADMIN",
					clock.instant()));
	}

	@Test
	void refusesAnUnknownAccount() {
		SignedIn admin = confirmedAdmin();

		assertThat(changeRole(admin, UUID.randomUUID(), "MODERATOR")).hasStatus(HttpStatus.NOT_FOUND)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("account-not-found");
	}

	@Test
	void refusesAnUnverifiedAccount() {
		SignedIn admin = confirmedAdmin();
		Account target = support().createAccount("Target" + test, "target" + test + "@example.org", false,
				AccountRole.MEMBER);

		assertThat(changeRole(admin, target.getId(), "MODERATOR")).hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("account-not-verified");
	}

	@Test
	void refusesAnUnknownRole() {
		SignedIn admin = confirmedAdmin();
		Account target = account("Target", AccountRole.MEMBER);

		assertThat(changeRole(admin, target.getId(), "OWNER")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(changeRole(admin, target.getId(), null)).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void requiresTheCsrfToken() {
		SignedIn admin = confirmedAdmin();
		Account target = account("Target", AccountRole.MEMBER);

		MvcTestResult result = mvc.put()
			.uri("/api/admin/accounts/{id}/role", target.getId())
			.session(admin.session())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"role\":\"MODERATOR\"}")
			.exchange();

		assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(accounts.findById(target.getId()).orElseThrow().getRole()).isEqualTo(AccountRole.MEMBER);
	}

	@Test
	void logsTheChangeWithoutTheEmailAddress(CapturedOutput output) {
		SignedIn admin = confirmedAdmin();
		Account target = account("Target", AccountRole.MEMBER);

		changeRole(admin, target.getId(), "MODERATOR");

		assertThat(output).contains("Role of account " + target.getId() + " changed from MEMBER to MODERATOR by")
			.doesNotContain(target.getEmail());
	}

	private SignedIn confirmedAdmin() {
		return support().confirmed(support().signedIn("Karim" + test, adminEmail(), AccountRole.ADMIN), events);
	}

	private Account account(String pseudo, AccountRole role) {
		return support().createAccount(pseudo + test, pseudo.toLowerCase() + test + "@example.org", true, role);
	}

	private String adminEmail() {
		return "karim" + test + "@example.org";
	}

	private MvcTestResult changeRole(SignedIn admin, UUID id, String role) {
		String json = role == null ? "{}" : "{\"role\":\"%s\"}".formatted(role);
		return support().put("/api/admin/accounts/" + id + "/role", json, admin.session(), admin.csrf());
	}

	private SignedInTestSupport support() {
		return new SignedInTestSupport(mvc, accounts, passwordEncoder, clock, "10.7.0." + test);
	}

}
