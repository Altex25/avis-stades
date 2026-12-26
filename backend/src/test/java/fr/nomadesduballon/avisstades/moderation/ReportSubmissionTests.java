package fr.nomadesduballon.avisstades.moderation;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import fr.nomadesduballon.avisstades.RealCsrfToken;
import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.reviews.ReviewSamples;

/**
 * Report of a review by a signed-in account, from the request to the database.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@RecordApplicationEvents
@ExtendWith(OutputCaptureExtension.class)
class ReportSubmissionTests {

	private static final String LENS = "stade-bollaert-delelis";

	private static final String FAKE = "{\"reason\":\"FAKE\"}";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ApplicationEvents events;

	@MockitoBean
	JavaMailSender mailSender;

	ReviewSamples samples;

	UUID review;

	UUID reporter;

	@BeforeEach
	void publishAReview() {
		samples = new ReviewSamples(jdbc);
		samples.clear();
		review = samples.on(LENS).comment("Avis douteux").save();
		reporter = samples.account();
	}

	@AfterEach
	void removeReviews() {
		samples.clear();
	}

	@Test
	void savesAReport() {
		MvcTestResult result = send(reporter, review, "{\"reason\":\"OTHER\",\"details\":\"  Copié ailleurs. \"}");

		assertThat(result).hasStatus(HttpStatus.CREATED).body().isEmpty();
		assertThat(jdbc
			.sql("SELECT review_id || '/' || reporter_id || '/' || reason || '/' || details || '/' || status FROM report")
			.query(String.class)
			.single()).isEqualTo(review + "/" + reporter + "/OTHER/Copié ailleurs./PENDING");
		assertThat(events.stream(ReviewReported.class)).singleElement()
			.satisfies(event -> assertThat(event.stadiumId()).isEqualTo(samples.stadiumId(LENS)));
	}

	@Test
	void savesNothingWhenAFieldIsInvalid() {
		assertThat(send(reporter, review, "{\"reason\":\"OTHER\",\"details\":\" \"}")).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.isLenientlyEqualTo("{\"errors\":[{\"field\":\"details\",\"code\":\"required\"}]}");
		assertThat(send(reporter, review, "{}")).bodyJson()
			.isLenientlyEqualTo("{\"errors\":[{\"field\":\"reason\",\"code\":\"required\"}]}");
		assertThat(reportCount()).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "null", "pas du JSON", "{\"reason\":\"VENGEANCE\"}" })
	void refusesAnUnreadableBodyWithoutEchoingIt(String body) {
		MvcTestResult result = send(reporter, review, body);

		assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(result).bodyText().contains("Invalid request").doesNotContain("errors", "VENGEANCE", "pas");
	}

	@Test
	void refusesASecondReportAndOnesOwnReview() {
		UUID own = samples.on(LENS).by(reporter).save();
		send(reporter, review, FAKE);

		assertThat(send(reporter, review, FAKE)).hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.isLenientlyEqualTo("{\"code\":\"already-reported\"}");
		assertThat(send(reporter, own, FAKE)).hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.isLenientlyEqualTo("{\"code\":\"own-review\"}");
		assertThat(reportCount()).isEqualTo(1);
	}

	@Test
	void keepsOneReportWhenSentTwiceAtOnce() throws Exception {
		RequestPostProcessor token = RealCsrfToken.from(mvc);
		CyclicBarrier together = new CyclicBarrier(2);
		Callable<Integer> attempt = () -> {
			together.await(5, SECONDS);
			return send(reporter, review, FAKE, token).getResponse().getStatus();
		};
		try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
			List<Future<Integer>> attempts = List.of(pool.submit(attempt), pool.submit(attempt));

			assertThat(List.of(attempts.get(0).get(20, SECONDS), attempts.get(1).get(20, SECONDS)))
				.containsExactlyInAnyOrder(201, 409);
		}
		assertThat(reportCount()).isEqualTo(1);
	}

	@Test
	void letsSeveralMembersReportTheSameReview() {
		assertThat(send(reporter, review, FAKE)).hasStatus(HttpStatus.CREATED);
		assertThat(send(samples.account(), review, FAKE)).hasStatus(HttpStatus.CREATED);
	}

	@Test
	void saysTheSameForAHiddenAndAnUnknownReview() throws Exception {
		UUID hidden = samples.on(LENS).hidden().save();

		MvcTestResult first = send(reporter, hidden, FAKE);
		MvcTestResult second = send(reporter, UUID.randomUUID(), FAKE);

		assertThat(first).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(second).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(first.getResponse().getContentAsString().replaceAll("[0-9a-f-]{36}", ""))
			.isEqualTo(second.getResponse().getContentAsString().replaceAll("[0-9a-f-]{36}", ""));
	}

	@Test
	void limitsTheNumberOfReportsPerHour() {
		for (int sent = 0; sent < 10; sent++) {
			assertThat(send(reporter, samples.on(LENS).save(), FAKE)).hasStatus(HttpStatus.CREATED);
		}

		assertThat(send(reporter, review, FAKE)).hasStatus(HttpStatus.TOO_MANY_REQUESTS)
			.hasHeader("Retry-After", "3600");
	}

	@Test
	void requiresASignedInAccount() {
		assertThat(mvc.post()
			.uri("/api/reviews/{id}/reports", review)
			.with(RealCsrfToken.from(mvc))
			.contentType(MediaType.APPLICATION_JSON)
			.content(FAKE)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mvc.post()
			.uri("/api/reviews/{id}/reports", review)
			.with(user(reporter.toString()).roles("MEMBER"))
			.contentType(MediaType.APPLICATION_JSON)
			.content(FAKE)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(reportCount()).isZero();
	}

	@Test
	void neverTellsWhoReported(CapturedOutput output) {
		String pseudo = jdbc.sql("SELECT pseudo FROM user_account WHERE id = :id")
			.param("id", reporter)
			.query(String.class)
			.single();
		send(reporter, review, "{\"reason\":\"FAKE\",\"details\":\"Phrase reconnaissable\"}");
		UUID stadium = samples.stadiumId(LENS);

		for (String path : List.of("/api/stadiums/" + stadium + "/reviews",
				"/api/stadiums/" + stadium + "/reviews/" + review, "/api/stadiums/" + stadium + "/statistics")) {
			assertThat(mvc.get().uri(path)).hasStatusOk()
				.bodyText()
				.doesNotContain(reporter.toString(), pseudo, "Phrase reconnaissable", "report");
		}
		assertThat(output.getAll()).contains(review.toString())
			.doesNotContain("Phrase reconnaissable", reporter.toString());
	}

	private MvcTestResult send(UUID account, UUID reviewId, String body) {
		return send(account, reviewId, body, RealCsrfToken.from(mvc));
	}

	private MvcTestResult send(UUID account, UUID reviewId, String body, RequestPostProcessor csrfToken) {
		return mvc.post()
			.uri("/api/reviews/{id}/reports", reviewId)
			.with(user(account.toString()).roles("MEMBER"))
			.with(csrfToken)
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

	private int reportCount() {
		return jdbc.sql("SELECT count(*) FROM report").query(Integer.class).single();
	}

}
