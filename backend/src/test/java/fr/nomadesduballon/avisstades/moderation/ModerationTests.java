package fr.nomadesduballon.avisstades.moderation;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeoutException;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import fr.nomadesduballon.avisstades.RealCsrfToken;
import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.reviews.Criterion;
import fr.nomadesduballon.avisstades.reviews.ReviewSamples;

/**
 * Queue, reviews, decisions and journal of the moderation, from the request to the database.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class ModerationTests {

	private static final String LENS = "stade-bollaert-delelis";

	private static final String MILAN = "san-siro";

	private static final Instant MONDAY = Instant.parse("2026-12-21T10:00:00Z");

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	Reports reports;

	@Autowired
	ReviewReporting reporting;

	@Autowired
	PlatformTransactionManager transactions;

	@MockitoBean
	JavaMailSender mailSender;

	ReviewSamples samples;

	UUID moderator;

	@BeforeEach
	void createModerator() {
		samples = new ReviewSamples(jdbc);
		samples.clear();
		moderator = samples.account();
	}

	@AfterEach
	void removeReviews() {
		samples.clear();
	}

	@Test
	void listsReportedReviewsFromTheOldestReport() {
		UUID recent = samples.on(LENS).comment("Récent").save();
		UUID old = samples.on(MILAN).comment("x".repeat(150)).save();
		UUID bare = samples.on(MILAN).save();
		samples.on(LENS).save();
		report(recent, ReportReason.FAKE, MONDAY.plusSeconds(60));
		report(old, ReportReason.OFF_TOPIC, MONDAY);
		report(old, ReportReason.OFFENSIVE, MONDAY.plusSeconds(120));
		report(old, ReportReason.OFFENSIVE, MONDAY.plusSeconds(180));
		report(bare, ReportReason.FAKE, MONDAY.plusSeconds(90));
		report(UUID.randomUUID(), ReportReason.FAKE, MONDAY.minusSeconds(60));

		MvcTestResult queue = get("queue");

		assertThat(this.<List<String>>read(queue, "$.reviews[*].id")).containsExactly(old.toString(),
				recent.toString(), bare.toString());
		assertThat(queue).bodyJson().isLenientlyEqualTo("""
				{"hasMore":false,"reviews":[{"stadium":"San Siro","firstReportedAt":"2026-12-21T10:00:00Z",
				  "excerpt":"%s…","reasons":[{"reason":"OFFENSIVE","count":2},{"reason":"OFF_TOPIC","count":1}]},
				 {"excerpt":"Récent"},{"excerpt":null}]}""".formatted("x".repeat(120)));
	}

	@Test
	void splitsTheQueueIntoPages() {
		for (int review = 0; review < 21; review++) {
			report(samples.on(LENS).save(), ReportReason.FAKE, MONDAY.plusSeconds(review));
		}

		assertThat(get("queue")).bodyJson().isLenientlyEqualTo("{\"total\":21,\"hasMore\":true}");
		assertThat(this.<List<String>>read(get("queue"), "$.reviews[*].id")).hasSize(20);
		assertThat(this.<List<String>>read(get("queue?page=1"), "$.reviews[*].id")).hasSize(1);
		assertThat(get("queue?page=-1")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(get("decisions?page=x")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void showsAReviewWithItsReports() {
		UUID author = samples.account();
		UUID review = samples.on(LENS).by(author).rated(Criterion.ACCESS, 2).from("Hazebrouck").comment("Texte").save();
		UUID reporter = report(review, ReportReason.OTHER, MONDAY, "Copié ailleurs");
		report(review, ReportReason.FAKE, MONDAY);

		MvcTestResult result = get("reviews/" + review);

		assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
				{"stadium":"Stade Bollaert-Delelis","own":false,"pendingReports":2,"decisions":[],
				 "review":{"id":"%s","comment":"Texte","rating":2.0,"hidden":false},
				 "reasons":[{"reason":"FAKE","count":1,"details":[]},
				            {"reason":"OTHER","count":1,"details":["Copié ailleurs"]}]}""".formatted(review));
		assertThat(result).bodyText()
			.doesNotContain("Hazebrouck", reporter.toString(), pseudo(reporter), author.toString());
		assertThat(get("reviews/" + samples.on(LENS).save())).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(get("reviews/" + UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(get("reviews/pas-un-uuid")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void hidesAReview(CapturedOutput output) {
		UUID review = samples.on(LENS).save();
		report(review, ReportReason.OFFENSIVE, MONDAY);
		report(review, ReportReason.FAKE, MONDAY);

		assertThat(decide(moderator, review, hide(2, "Insulte le personnel"))).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(mvc.get().uri("/api/stadiums/{s}/reviews/{r}", samples.stadiumId(LENS), review))
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(get("queue")).bodyJson().isLenientlyEqualTo("{\"total\":0,\"reviews\":[]}");
		String decision = """
				{"stadium":"Stade Bollaert-Delelis","reviewId":"%s","outcome":"HIDDEN","ground":"OFFENSIVE",
				 "statement":"Insulte le personnel","moderator":"%s","erased":false}""".formatted(review,
				pseudo(moderator));
		assertThat(get("decisions")).bodyJson().isLenientlyEqualTo("{\"hasMore\":false,\"decisions\":[" + decision + "]}");
		assertThat(this.<String>read(get("decisions"), "$.decisions[0].decidedAt")).startsWith("20");
		assertThat(get("reviews/" + review)).bodyJson()
			.isLenientlyEqualTo("{\"pendingReports\":0,\"review\":{\"hidden\":true},\"decisions\":[{\"outcome\":\"HIDDEN\"}]}");
		assertThat(output.getAll()).contains(review.toString()).doesNotContain("Insulte le personnel");
	}

	@Test
	void keepsAReviewUntilSomeoneElseReportsIt() {
		UUID review = samples.on(LENS).save();
		report(review, ReportReason.FAKE, MONDAY);

		assertThat(decide(moderator, review, "{\"outcome\":\"KEPT\",\"pendingReports\":1}"))
			.hasStatus(HttpStatus.NO_CONTENT);

		assertThat(mvc.get().uri("/api/stadiums/{s}/reviews/{r}", samples.stadiumId(LENS), review)).hasStatusOk();
		assertThat(get("queue")).bodyJson().isLenientlyEqualTo("{\"total\":0}");
		assertThat(jdbc.sql("SELECT status FROM report").query(String.class).single()).isEqualTo("HANDLED");
		report(review, ReportReason.OFF_TOPIC, MONDAY);
		assertThat(get("queue")).bodyJson()
			.isLenientlyEqualTo("{\"total\":1,\"reviews\":[{\"reasons\":[{\"reason\":\"OFF_TOPIC\",\"count\":1}]}]}");
	}

	@Test
	void restoresAReview() {
		UUID review = samples.on(LENS).save();
		report(review, ReportReason.FAKE, MONDAY);
		decide(moderator, review, hide(1, "Faux"));

		assertThat(decide(moderator, review, "{\"outcome\":\"RESTORED\"}")).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.isLenientlyEqualTo("{\"errors\":[{\"field\":\"statement\",\"code\":\"required\"}]}");
		String hiding = read(get("reviews/" + review), "$.decisions[0].id");
		String restore = "{\"outcome\":\"RESTORED\",\"statement\":\"Billet fourni\",\"lastDecision\":\"%s\"}"
			.formatted(hiding);
		assertThat(decide(moderator, review, restore)).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(mvc.get().uri("/api/stadiums/{s}/reviews/{r}", samples.stadiumId(LENS), review)).hasStatusOk();
		assertThat(this.<List<String>>read(get("decisions"), "$.decisions[*].outcome")).containsExactly("RESTORED",
				"HIDDEN");
		assertOutdated(decide(moderator, review, restore));
	}

	@Test
	void refusesADecisionOnAnOutdatedPage() {
		UUID review = samples.on(LENS).save();
		report(review, ReportReason.FAKE, MONDAY);
		report(review, ReportReason.OFFENSIVE, MONDAY);

		assertOutdated(decide(moderator, review, hide(1, "Faux")));

		assertThat(get("queue")).bodyJson().isLenientlyEqualTo("{\"total\":1}");
		assertThat(jdbc.sql("SELECT count(*) FROM moderation_decision").query(Integer.class).single()).isZero();
		assertThat(mvc.get().uri("/api/stadiums/{s}/reviews/{r}", samples.stadiumId(LENS), review)).hasStatusOk();
	}

	@Test
	void refusesADecisionThatIgnoresTheOneOfAColleague() {
		UUID review = samples.on(LENS).save();
		report(review, ReportReason.FAKE, MONDAY);
		decide(samples.account(), review, "{\"outcome\":\"KEPT\",\"pendingReports\":1}");
		report(review, ReportReason.PERSONAL_DATA, MONDAY);

		assertOutdated(decide(moderator, review, hide(1, "Faux")));

		assertThat(get("queue")).bodyJson().isLenientlyEqualTo("{\"total\":1}");
		String last = read(get("reviews/" + review), "$.decisions[0].id");
		assertThat(decide(moderator, review,
				hide(1, "Faux").replace("}", ",\"lastDecision\":\"%s\"}".formatted(last))))
			.hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void takesNoReportOnAReviewBeingHidden() throws Exception {
		UUID review = samples.on(LENS).save();
		UUID reporter = samples.account();
		try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
			Future<?> report = new TransactionTemplate(transactions).execute(status -> {
				jdbc.sql("UPDATE review SET status = 'HIDDEN' WHERE id = :id").param("id", review).update();
				Future<?> sent = pool.submit(() -> reporting.report(reporter, review,
						new ReportSubmission(ReportReason.FAKE, null)));
				assertThatExceptionOfType(TimeoutException.class).isThrownBy(() -> sent.get(1, SECONDS));
				return sent;
			});

			assertThatExceptionOfType(ExecutionException.class).isThrownBy(() -> report.get(10, SECONDS))
				.withCauseInstanceOf(ReviewNotPublishedException.class);
		}
		assertThat(jdbc.sql("SELECT count(*) FROM report").query(Integer.class).single()).isZero();
	}

	@Test
	void keepsOneDecisionWhenTwoArriveAtOnce() throws Exception {
		UUID review = samples.on(LENS).save();
		report(review, ReportReason.FAKE, MONDAY);
		UUID colleague = samples.account();
		RequestPostProcessor token = RealCsrfToken.from(mvc);
		CyclicBarrier together = new CyclicBarrier(2);
		Callable<Integer> hiding = () -> {
			together.await(5, SECONDS);
			return decide(moderator, review, hide(1, "Faux"), token).getResponse().getStatus();
		};
		Callable<Integer> keeping = () -> {
			together.await(5, SECONDS);
			return decide(colleague, review, "{\"outcome\":\"KEPT\",\"pendingReports\":1}", token).getResponse()
				.getStatus();
		};
		try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
			List<Future<Integer>> attempts = List.of(pool.submit(hiding), pool.submit(keeping));

			assertThat(List.of(attempts.get(0).get(20, SECONDS), attempts.get(1).get(20, SECONDS)))
				.containsExactlyInAnyOrder(204, 409);
		}
		assertThat(jdbc.sql("SELECT count(*) FROM moderation_decision").query(Integer.class).single()).isEqualTo(1);
	}

	@Test
	void refusesOnesOwnReview() {
		UUID review = samples.on(LENS).by(moderator).save();
		report(review, ReportReason.FAKE, MONDAY, "J'étais à côté de lui");

		assertThat(get("reviews/" + review)).bodyJson()
			.isLenientlyEqualTo(
					"{\"own\":true,\"reasons\":[{\"reason\":\"FAKE\",\"count\":1,\"details\":[]}]}");
		assertThat(decide(moderator, review, hide(1, "Faux"))).hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.isLenientlyEqualTo("{\"code\":\"own-review\"}");
	}

	@Test
	void savesNothingWhenAFieldIsInvalid() {
		UUID review = samples.on(LENS).save();
		report(review, ReportReason.FAKE, MONDAY);

		assertThat(decide(moderator, review, "{\"outcome\":\"HIDDEN\",\"pendingReports\":1}"))
			.hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.isLenientlyEqualTo("""
					{"errors":[{"field":"ground","code":"required"},{"field":"statement","code":"required"}]}""");
		assertThat(decide(moderator, review, "{\"outcome\":\"BANNI\"}")).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyText()
			.doesNotContain("BANNI");
		assertThat(decide(moderator, UUID.randomUUID(), hide(1, "Faux"))).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(get("queue")).bodyJson().isLenientlyEqualTo("{\"total\":1}");
	}

	@Test
	void leavesNothingBehindWhenTheAuthorDeletesAtTheSameTime() throws Exception {
		UUID author = samples.account();
		RequestPostProcessor token = RealCsrfToken.from(mvc);
		for (int attempt = 0; attempt < 5; attempt++) {
			UUID review = samples.on(LENS).by(author).save();
			report(review, ReportReason.FAKE, MONDAY);
			CyclicBarrier together = new CyclicBarrier(2);
			try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
				Future<Integer> hiding = pool.submit(() -> {
					together.await(5, SECONDS);
					return decide(moderator, review, hide(1, "Faux"), token).getResponse().getStatus();
				});
				Future<Integer> deleting = pool.submit(() -> {
					together.await(5, SECONDS);
					return mvc.delete()
						.uri("/api/account/reviews/{id}", review)
						.with(user(author.toString()).roles("MEMBER"))
						.with(token)
						.exchange()
						.getResponse()
						.getStatus();
				});

				assertThat(hiding.get(20, SECONDS)).isIn(204, 404);
				assertThat(deleting.get(20, SECONDS)).isEqualTo(204);
			}
			assertThat(jdbc.sql("SELECT count(*) FROM review").query(Integer.class).single()).isZero();
		}
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			assertThat(jdbc.sql("SELECT count(*) FROM report").query(Integer.class).single()).isZero();
			assertThat(jdbc.sql("SELECT count(*) FROM moderation_decision WHERE NOT erased").query(Integer.class).single())
				.isZero();
		});
	}

	private void assertOutdated(MvcTestResult result) {
		assertThat(result).hasStatus(HttpStatus.CONFLICT).bodyJson().isLenientlyEqualTo("{\"code\":\"outdated\"}");
	}

	private static String hide(int pendingReports, String statement) {
		return "{\"outcome\":\"HIDDEN\",\"ground\":\"OFFENSIVE\",\"statement\":\"%s\",\"pendingReports\":%d}"
			.formatted(statement, pendingReports);
	}

	private UUID report(UUID review, ReportReason reason, Instant reportedAt) {
		return report(review, reason, reportedAt, null);
	}

	private UUID report(UUID review, ReportReason reason, Instant reportedAt, String details) {
		UUID reporter = samples.account();
		reports.insert(UUID.randomUUID(), review, reporter, new NewReport(reason, details), reportedAt);
		return reporter;
	}

	private String pseudo(UUID account) {
		return jdbc.sql("SELECT pseudo FROM user_account WHERE id = :id").param("id", account).query(String.class).single();
	}

	private MvcTestResult get(String path) {
		return mvc.get().uri(java.net.URI.create("/api/moderation/" + path)).with(confirmed(moderator)).exchange();
	}

	private MvcTestResult decide(UUID account, UUID review, String body) {
		return decide(account, review, body, RealCsrfToken.from(mvc));
	}

	private MvcTestResult decide(UUID account, UUID review, String body, RequestPostProcessor csrfToken) {
		return mvc.post()
			.uri("/api/moderation/reviews/{id}/decisions", review)
			.with(confirmed(account))
			.with(csrfToken)
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

	private static RequestPostProcessor confirmed(UUID account) {
		List<org.springframework.security.core.GrantedAuthority> authorities = new ArrayList<>();
		authorities.add(new SimpleGrantedAuthority("ROLE_MODERATOR"));
		authorities.add(FactorGrantedAuthority.fromAuthority(FactorGrantedAuthority.PASSWORD_AUTHORITY));
		authorities.add(FactorGrantedAuthority.fromAuthority(FactorGrantedAuthority.OTT_AUTHORITY));
		return user(account.toString()).authorities(authorities);
	}

	private <V> V read(MvcTestResult result, String path) {
		try {
			return JsonPath.read(result.getResponse().getContentAsString(), path);
		}
		catch (java.io.UnsupportedEncodingException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
