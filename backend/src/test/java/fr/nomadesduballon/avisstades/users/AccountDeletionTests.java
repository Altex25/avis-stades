package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.io.UnsupportedEncodingException;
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

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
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
import fr.nomadesduballon.avisstades.reviews.ReviewSamples;
import fr.nomadesduballon.avisstades.users.SignedInTestSupport.SignedIn;

@Import({ TestcontainersConfiguration.class, AccountRegistrationTests.Clocks.class })
@SpringBootTest
@AutoConfigureMockMvc
@RecordApplicationEvents
@ExtendWith(OutputCaptureExtension.class)
class AccountDeletionTests {

	private static final AtomicInteger SEQUENCE = new AtomicInteger();

	private static final String DELETION = "/api/account/deletion";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	AccountRepository accounts;

	@Autowired
	AccountDeletion accountDeletion;

	@Autowired
	EmailVerificationTokenRepository tokens;

	@Autowired
	OneTimeCodeRepository oneTimeCodes;

	@Autowired
	RoleChangeRepository roleChanges;

	@Autowired
	PseudoReservationRepository reservations;

	@Autowired
	PasswordEncoder passwordEncoder;

	@Autowired
	MutableClock clock;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ApplicationEvents events;

	@MockitoBean
	JavaMailSender mailSender;

	private final int test = SEQUENCE.incrementAndGet();

	private final String pseudo = "Marc" + test;

	private final String email = "marc" + test + "@example.org";

	@AfterEach
	void deleteAccounts() {
		new ReviewSamples(jdbc).clear();
		roleChanges.deleteAll();
		reservations.deleteAll();
		accounts.deleteAll();
		clock.advance(Duration.ofHours(2));
	}

	@Test
	void describesTheSignedInAccount() {
		SignedIn marc = member();

		MvcTestResult result = mvc.get().uri("/api/account").session(marc.session()).exchange();

		assertThat(result).hasStatusOk();
		assertThat(result).bodyJson().extractingPath("$.pseudo").isEqualTo(pseudo);
		assertThat(result).bodyJson().extractingPath("$.email").isEqualTo(email);
		assertThat(result).bodyJson().extractingPath("$.role").isEqualTo("MEMBER");
		assertThat(result).bodyJson().extractingPath("$.registeredAt").isEqualTo(clock.instant().toString());
	}

	@Test
	void refusesAVisitor() {
		assertThat(mvc.get().uri("/api/account").exchange()).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(support().post(DELETION, password(SignedInTestSupport.PASSWORD), new MockHttpSession(),
				support().csrfCookie()))
			.hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void erasesTheReviewsOfTheAccount() {
		SignedIn marc = member();
		UUID stadium = new ReviewSamples(jdbc).stadiumId("stade-bollaert-delelis");
		assertThat(review(marc, stadium)).hasStatus(HttpStatus.CREATED);
		await().atMost(10, TimeUnit.SECONDS).untilAsserted(() -> assertThat(reviewCount(stadium)).isEqualTo(1));

		assertThat(support().post(DELETION, password(SignedInTestSupport.PASSWORD), marc.session(), marc.csrf()))
			.hasStatus(HttpStatus.NO_CONTENT);

		await().atMost(10, TimeUnit.SECONDS).untilAsserted(() -> assertThat(reviewCount(stadium)).isZero());
		assertThat(mvc.get().uri("/api/stadiums/{id}/reviews", stadium)).bodyJson()
			.isEqualTo("{\"reviews\":[],\"hasMore\":false}");
	}

	@Test
	void keepsTheReportsWithoutTheAccount() {
		SignedIn marc = member();
		UUID review = new ReviewSamples(jdbc).on("stade-bollaert-delelis").save();
		assertThat(support().post("/api/reviews/" + review + "/reports", "{\"reason\":\"FAKE\"}", marc.session(),
				marc.csrf()))
			.hasStatus(HttpStatus.CREATED);

		assertThat(support().post(DELETION, password(SignedInTestSupport.PASSWORD), marc.session(), marc.csrf()))
			.hasStatus(HttpStatus.NO_CONTENT);

		await().atMost(10, TimeUnit.SECONDS)
			.untilAsserted(() -> assertThat(
					jdbc.sql("SELECT count(*) FROM report WHERE reason = 'FAKE' AND reporter_id IS NULL")
						.query(Integer.class)
						.single())
				.isEqualTo(1));
	}

	@Test
	@DisplayName("Given an account no longer verified, when it sends a review, then nothing is saved")
	void refusesAReviewFromAnUnverifiedAccount() {
		SignedIn marc = member();
		UUID stadium = new ReviewSamples(jdbc).stadiumId("stade-bollaert-delelis");
		jdbc.sql("UPDATE user_account SET status = 'UNVERIFIED', verified_at = NULL WHERE pseudo = :pseudo")
			.param("pseudo", pseudo)
			.update();

		assertThat(review(marc, stadium)).hasStatus(HttpStatus.FORBIDDEN);

		assertThat(jdbc.sql("SELECT count(*) FROM review").query(Integer.class).single()).isZero();
	}

	private MvcTestResult review(SignedIn author, UUID stadium) {
		return support().post("/api/stadiums/" + stadium + "/reviews", """
				{"id":"%s","visitedOn":"2026-11-09","costs":{"TICKET":30},
				 "ratings":{"ATMOSPHERE":5,"CATERING":4,"ACCESS":4,"COMFORT":4,"VALUE_FOR_MONEY":4}}"""
			.formatted(UUID.randomUUID()), author.session(), author.csrf());
	}

	private int reviewCount(UUID stadium) throws UnsupportedEncodingException {
		return JsonPath.read(mvc.get()
			.uri("/api/stadiums/{id}/statistics", stadium)
			.exchange()
			.getResponse()
			.getContentAsString(), "$.reviewCount");
	}

	@Test
	void requiresTheCsrfToken() {
		SignedIn marc = member();

		MvcTestResult result = mvc.post()
			.uri(DELETION)
			.session(marc.session())
			.contentType(MediaType.APPLICATION_JSON)
			.content(password(SignedInTestSupport.PASSWORD))
			.exchange();

		assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(accounts.findByNormalizedEmail(email)).isPresent();
	}

	@Test
	void refusesAnEmptyPassword() {
		SignedIn marc = member();

		assertThat(delete(marc, "")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(support().post(DELETION, "{}", marc.session(), marc.csrf())).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(accounts.findByNormalizedEmail(email)).isPresent();
	}

	@Test
	void keepsTheAccountWhenThePasswordIsWrong() {
		SignedIn marc = member();

		MvcTestResult result = delete(marc, "Tribune-Sud8");

		assertThat(result).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("wrong-password");
		assertThat(accounts.findByNormalizedEmail(email)).isPresent();
	}

	@Test
	void comparesThePasswordAsTyped() {
		SignedIn marc = member();

		assertThat(delete(marc, " " + SignedInTestSupport.PASSWORD + " ")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(accounts.findByNormalizedEmail(email)).isPresent();
	}

	@Test
	void slowsDownAfterFiveWrongPasswords() {
		SignedIn marc = member();
		for (int attempt = 0; attempt < LoginThrottle.FREE_FAILURES; attempt++) {
			assertThat(delete(marc, "Tribune-Sud8")).hasStatus(HttpStatus.BAD_REQUEST);
		}

		MvcTestResult throttled = delete(marc, SignedInTestSupport.PASSWORD);

		assertThat(throttled).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
		assertThat(Long.parseLong(throttled.getResponse().getHeader(HttpHeaders.RETRY_AFTER))).isPositive();
		assertThat(accounts.findByNormalizedEmail(email)).isPresent();
	}

	@Test
	void countsTheFailuresTogetherWithSignIn() {
		SignedIn marc = member();
		for (int attempt = 0; attempt < LoginThrottle.FREE_FAILURES; attempt++) {
			delete(marc, "Tribune-Sud8");
		}

		assertThat(support().signIn(email, SignedInTestSupport.PASSWORD, new MockHttpSession()))
			.hasStatus(HttpStatus.TOO_MANY_REQUESTS);
	}

	@Test
	void deletesTheAccountAndWhatDependsOnIt() {
		SignedIn marc = member();
		UUID id = id();
		tokens.save(new EmailVerificationToken("token-" + test, id, clock.instant().plus(Duration.ofHours(1))));
		oneTimeCodes.save(new OneTimeCode(id, "hmac-" + test, clock.instant(),
				clock.instant().plus(Duration.ofMinutes(5))));
		roleChanges.save(RoleChange.of(id, id, AccountRole.MEMBER, AccountRole.MODERATOR, clock.instant()));

		assertThat(delete(marc, SignedInTestSupport.PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(accounts.findById(id)).isEmpty();
		assertThat(tokens.findById("token-" + test)).isEmpty();
		assertThat(oneTimeCodes.findAll()).noneMatch(code -> id.equals(code.getAccountId()));
		assertThat(roleChanges.findAll()).singleElement().satisfies(change -> {
			assertThat(change.getAccountId()).isNull();
			assertThat(change.getAuthorId()).isNull();
		});
	}

	@Test
	void deletesTheAccountEvenWhenTheEmailFails() {
		doThrow(new MailSendException("SMTP server down")).when(mailSender).send(any(SimpleMailMessage.class));
		SignedIn marc = member();

		assertThat(delete(marc, SignedInTestSupport.PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(accounts.findByNormalizedEmail(email)).isEmpty();
	}

	@Test
	void publishesTheDeletionWithoutPersonalData() {
		SignedIn marc = member();
		UUID id = id();

		delete(marc, SignedInTestSupport.PASSWORD);

		assertThat(events.stream(AccountDeleted.class)).containsExactly(new AccountDeleted(id, clock.instant()));
		assertThat(events.stream(AccountDeletionEmailRequested.class))
			.containsExactly(new AccountDeletionEmailRequested(pseudo, email, clock.instant()));
	}

	@Test
	void endsTheSessionOfTheRequest() {
		SignedIn marc = member();

		MvcTestResult result = delete(marc, SignedInTestSupport.PASSWORD);

		assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(cleared(result, "JSESSIONID")).isTrue();
		assertThat(cleared(result, "XSRF-TOKEN")).isTrue();
		assertThat(support().currentSession(marc.session())).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void endsTheOtherSessionsOfTheAccount() {
		SignedIn marc = member();
		MvcTestResult other = support().signIn(email, SignedInTestSupport.PASSWORD, new MockHttpSession());

		delete(marc, SignedInTestSupport.PASSWORD);

		assertThat(support().currentSession(SignedInTestSupport.session(other))).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void letsTheAddressRegisterAgain() {
		SignedIn marc = member();
		delete(marc, SignedInTestSupport.PASSWORD);

		assertThat(register("Nouveau" + test)).hasStatus(HttpStatus.ACCEPTED);

		assertThat(accounts.findByNormalizedEmail(email)).hasValueSatisfying(
				account -> assertThat(account.isVerified()).isFalse());
	}

	@Test
	void holdsThePseudoForSevenDays() {
		SignedIn marc = member();
		delete(marc, SignedInTestSupport.PASSWORD);

		assertThat(register(pseudo.toUpperCase())).hasStatus(HttpStatus.CONFLICT);

		clock.advance(Duration.ofDays(7).plusMinutes(1));
		assertThat(register(pseudo)).hasStatus(HttpStatus.ACCEPTED);
	}

	@Test
	void extendsAnExistingReservationOfThePseudo() {
		SignedIn marc = member();
		reservations.save(new PseudoReservation(PseudoReservation.key(pseudo), clock.instant().plus(Duration.ofDays(1))));

		assertThat(delete(marc, SignedInTestSupport.PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(reservations.findAll()).singleElement()
			.satisfies(reservation -> assertThat(reservation.getExpiresAt())
				.isEqualTo(clock.instant().plus(Duration.ofDays(7))));
	}

	@Test
	void refusesTheLastAdmin() {
		SignedIn karim = support().signedIn(pseudo, email, AccountRole.ADMIN);

		assertThat(delete(karim, SignedInTestSupport.PASSWORD)).hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("last-admin");
		assertThat(accounts.findByNormalizedEmail(email)).isPresent();
	}

	@Test
	void letsAnAdminLeaveWhenAnotherAdminRemains() {
		SignedIn karim = support().signedIn(pseudo, email, AccountRole.ADMIN);
		support().createAccount("Other" + test, "other" + test + "@example.org", true, AccountRole.ADMIN);

		assertThat(delete(karim, SignedInTestSupport.PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(accounts.findByNormalizedEmail(email)).isEmpty();
	}

	@Test
	void refusesOneOfTwoLastAdminsLeavingAtOnce() throws Exception {
		Account first = support().createAccount("First" + test, "first" + test + "@example.org", true,
				AccountRole.ADMIN);
		Account second = support().createAccount("Second" + test, "second" + test + "@example.org", true,
				AccountRole.ADMIN);
		List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());

		runAtOnce(() -> accountDeletion.delete(first.getId()), () -> accountDeletion.delete(second.getId()),
				failures);

		assertThat(failures).singleElement().isInstanceOf(LastAdminException.class);
		assertThat(accounts.findAll().stream().filter(account -> account.getRole() == AccountRole.ADMIN)).hasSize(1);
	}

	@Test
	void aSecondDeletionOfTheSameAccountFailsCleanly() throws Exception {
		SignedIn marc = member();
		List<Integer> statuses = Collections.synchronizedList(new ArrayList<>());
		List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());
		Runnable deletion = () -> statuses
			.add(delete(marc, SignedInTestSupport.PASSWORD).getResponse().getStatus());

		runAtOnce(deletion, deletion, failures);

		assertThat(failures).isEmpty();
		assertThat(statuses).containsOnlyOnce(HttpStatus.NO_CONTENT.value());
		assertThat(statuses).allSatisfy(status -> assertThat(status).isLessThan(500));
		assertThat(accounts.findByNormalizedEmail(email)).isEmpty();
	}

	@Test
	void neverLogsTheAddressOrThePseudo(CapturedOutput output) {
		SignedIn marc = member();

		delete(marc, "Tribune-Sud8");
		delete(marc, SignedInTestSupport.PASSWORD);

		assertThat(output).contains("deleted from").doesNotContain(email).doesNotContain(pseudo);
	}

	@Test
	void keepsTheEmailOutOfTheEventDescription() {
		String description = new AccountDeletionEmailRequested(pseudo, email, clock.instant()).toString();

		assertThat(description).doesNotContain(email).doesNotContain(pseudo);
	}

	private SignedIn member() {
		return support().signedIn(pseudo, email, AccountRole.MEMBER);
	}

	private UUID id() {
		return accounts.findByNormalizedEmail(email).orElseThrow().getId();
	}

	private MvcTestResult delete(SignedIn signedIn, String password) {
		return support().post(DELETION, password(password), signedIn.session(), signedIn.csrf());
	}

	private MvcTestResult register(String newPseudo) {
		return support().post("/api/accounts", """
				{"pseudo":"%s","email":"%s","password":"Virage-Est-2026","termsAccepted":true}
				""".formatted(newPseudo, email), new MockHttpSession(), support().csrfCookie());
	}

	private static String password(String password) {
		return "{\"password\":\"%s\"}".formatted(password);
	}

	private static boolean cleared(MvcTestResult result, String name) {
		Cookie cookie = result.getResponse().getCookie(name);
		return cookie != null && cookie.getMaxAge() == 0;
	}

	private static void runAtOnce(Runnable first, Runnable second, List<Throwable> failures) throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		for (Runnable task : List.of(first, second)) {
			executor.submit(() -> {
				try {
					start.await();
					task.run();
				}
				catch (Throwable failure) {
					failures.add(failure);
				}
			});
		}
		start.countDown();
		executor.shutdown();
		assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
	}

	private SignedInTestSupport support() {
		return new SignedInTestSupport(mvc, accounts, passwordEncoder, clock, "10.9.0." + test);
	}

}
