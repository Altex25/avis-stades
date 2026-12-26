package fr.nomadesduballon.avisstades.reviews;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import fr.nomadesduballon.avisstades.RealCsrfToken;
import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.photos.JpegSamples;

/**
 * Submission of a review by a signed-in account, from the request to the database.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@RecordApplicationEvents
@ExtendWith(OutputCaptureExtension.class)
class ReviewSubmissionTests {

	private static final String LENS = "stade-bollaert-delelis";

	private static final String FIVE_RATINGS = """
			"ATMOSPHERE":5,"CATERING":4,"ACCESS":4,"COMFORT":4,"VALUE_FOR_MONEY":4""";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ApplicationEvents events;

	ReviewSamples samples;

	UUID author;

	UUID lens;

	@BeforeEach
	void createAuthor() {
		samples = new ReviewSamples(jdbc);
		samples.clear();
		author = samples.account();
		lens = samples.stadiumId(LENS);
	}

	@AfterEach
	void removeReviews() {
		samples.clear();
	}

	@Test
	void publishesAReview() {
		UUID id = UUID.randomUUID();
		samples.on(LENS).save();

		MvcTestResult result = send(author, lens, """
				{"id":"%s","visitedOn":"2026-11-09","ratings":{%s,"REDUCED_MOBILITY":3},
				 "costs":{"TRANSPORT":60.5,"FOOD":22},"transport":"TRAIN","departureCity":" Lille ",
				 "comment":" Belle ambiance. "}""".formatted(id, FIVE_RATINGS));

		String expected = """
				{"id":"%s","visitedOn":"2026-11-09","rating":4.0,"totalCost":82.5,"transport":"TRAIN",
				 "comment":"Belle ambiance.","demo":false}""".formatted(id);
		assertThat(result).hasStatus(HttpStatus.CREATED).bodyJson().isLenientlyEqualTo(expected);
		assertThat(this.<String>read(list(), "$.reviews[0].id")).isEqualTo(id.toString());
		assertThat(this.<String>read(list(), "$.reviews[0].author")).startsWith("S");
		assertThat(jdbc.sql("SELECT departure_city || '/' || transport_mode || '/' || author_id FROM review WHERE id = :id")
			.param("id", id)
			.query(String.class)
			.single()).isEqualTo("Lille/TRAIN/" + author);
		await().atMost(10, SECONDS)
			.untilAsserted(() -> assertThat(this.<Integer>read(statistics(), "$.reviewCount")).isEqualTo(2));
	}

	@Test
	void savesNothingWhenAFieldIsInvalid() {
		MvcTestResult result = send(author, lens, """
				{"id":"%s","visitedOn":"2999-01-01","ratings":{%s,"REDUCED_MOBILITY":4.5},"costs":{"FOOD":-1}}"""
			.formatted(UUID.randomUUID(), FIVE_RATINGS));

		assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().isLenientlyEqualTo("""
				{"detail":"Invalid request","errors":[{"field":"visitedOn","code":"future"},
				 {"field":"costs.FOOD","code":"negative"},{"field":"ratings.REDUCED_MOBILITY","code":"invalid"}]}""");
		assertThat(reviewCount()).isZero();
		assertThat(events.stream(ReviewPublished.class)).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "null", "pas du JSON", "{\"visitedOn\":\"2026-13-45\"}",
			"{\"ratings\":{\"PARKING\":4}}", "{\"transport\":\"FUSEE\"}", "{\"id\":\"pas-un-uuid\"}",
			"{\"ratings\":{\"ACCESS\":\"beaucoup\"}}" })
	void refusesAnUnreadableBodyWithoutEchoingIt(String body) {
		MvcTestResult result = send(author, lens, body);

		assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(result).bodyText()
			.contains("Invalid request")
			.doesNotContain("errors", "2026-13-45", "PARKING", "FUSEE", "pas", "beaucoup");
		assertThat(reviewCount()).isZero();
	}

	@Test
	void answersARepeatedRequestWithTheSameReview() throws Exception {
		String body = valid(UUID.randomUUID(), "2026-11-09");

		MvcTestResult first = send(author, lens, body);
		MvcTestResult second = send(author, lens, body);

		assertThat(first).hasStatus(HttpStatus.CREATED);
		assertThat(second).hasStatus(HttpStatus.OK);
		assertThat(second.getResponse().getContentAsString()).isEqualTo(first.getResponse().getContentAsString());
		assertThat(reviewCount()).isEqualTo(1);
		assertThat(events.stream(ReviewPublished.class)).hasSize(1);
	}

	@Test
	void createsOnlyOneReviewWhenSentTwiceAtOnce() throws Exception {
		String body = valid(UUID.randomUUID(), "2026-11-09");
		CyclicBarrier together = new CyclicBarrier(2);
		Callable<Integer> attempt = () -> {
			together.await(5, SECONDS);
			return send(author, lens, body).getResponse().getStatus();
		};
		try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
			List<Future<Integer>> attempts = List.of(pool.submit(attempt), pool.submit(attempt));

			assertThat(List.of(attempts.get(0).get(20, SECONDS), attempts.get(1).get(20, SECONDS)))
				.containsExactlyInAnyOrder(201, 200);
		}
		assertThat(reviewCount()).isEqualTo(1);
	}

	@Test
	void refusesASecondReviewOfTheSameVisit() {
		send(author, lens, valid(UUID.randomUUID(), "2026-11-09"));

		MvcTestResult second = send(author, lens, valid(UUID.randomUUID(), "2026-11-09"));

		assertThat(second).hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.isLenientlyEqualTo("{\"errors\":[{\"field\":\"visitedOn\",\"code\":\"already-reviewed\"}]}");
		assertThat(send(author, lens, valid(UUID.randomUUID(), "2026-11-10"))).hasStatus(HttpStatus.CREATED);
		assertThat(send(samples.account(), lens, valid(UUID.randomUUID(), "2026-11-09")))
			.hasStatus(HttpStatus.CREATED);
	}

	@Test
	void tellsNothingAboutSomeoneElsesReview() {
		UUID other = samples.on(LENS).comment("Un secret").save();

		MvcTestResult result = send(author, lens, valid(other, "2026-11-09"));

		assertThat(result).hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.isLenientlyEqualTo("{\"code\":\"id-conflict\"}");
		assertThat(result).bodyText().doesNotContain("Un secret", "visitedOn", other.toString());
	}

	@Test
	void refusesAnUnknownStadium() {
		assertThat(send(author, UUID.randomUUID(), valid(UUID.randomUUID(), "2026-11-09")))
			.hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void limitsTheNumberOfReviewsPerHour() {
		for (int day = 10; day < 20; day++) {
			assertThat(send(author, lens, valid(UUID.randomUUID(), "2026-10-" + day))).hasStatus(HttpStatus.CREATED);
		}

		assertThat(send(author, lens, valid(UUID.randomUUID(), "2026-10-20"))).hasStatus(HttpStatus.TOO_MANY_REQUESTS)
			.hasHeader("Retry-After", "3600");
	}

	@Test
	void refusesOnlyPhotosWithoutStorage() {
		MvcTestResult refused = mvc.post()
			.multipart()
			.uri("/api/stadiums/{id}/reviews", lens)
			.file(new MockMultipartFile("review", "", MediaType.APPLICATION_JSON_VALUE,
					with(valid(UUID.randomUUID(), "2026-11-09"), "\"photos\":[{\"decorative\":true}]")
						.getBytes(StandardCharsets.UTF_8)))
			.file(new MockMultipartFile("photos", JpegSamples.jpeg(20, 20)))
			.with(user(author.toString()).roles("MEMBER"))
			.with(RealCsrfToken.from(mvc))
			.exchange();

		assertThat(refused).hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
			.bodyJson()
			.isLenientlyEqualTo("{\"code\":\"photos-unavailable\"}");
		assertThat(reviewCount()).isZero();
		assertThat(send(author, lens, valid(UUID.randomUUID(), "2026-11-09"))).hasStatus(HttpStatus.CREATED);
	}

	@Test
	void requiresASignedInAccount() {
		String body = valid(UUID.randomUUID(), "2026-11-09");

		assertThat(mvc.post()
			.uri("/api/stadiums/{id}/reviews", lens)
			.with(RealCsrfToken.from(mvc))
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mvc.post()
			.uri("/api/stadiums/{id}/reviews", lens)
			.with(user(author.toString()).roles("MEMBER"))
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(reviewCount()).isZero();
	}

	@Test
	void ignoresAnAuthorInTheBody() {
		String forged = valid(UUID.randomUUID(), "2026-11-09").replaceFirst("\\{",
				"{\"author\":\"x\",\"authorId\":\"%s\",\"status\":\"HIDDEN\",".formatted(UUID.randomUUID()));

		assertThat(send(author, lens, forged)).hasStatus(HttpStatus.CREATED);
		assertThat(jdbc.sql("SELECT author_id FROM review WHERE status = 'PUBLISHED'").query(UUID.class).single())
			.isEqualTo(author);
	}

	@Test
	void keepsMarkupAsText() {
		String markup = "<script>alert(1)</script>";

		send(author, lens, with(valid(UUID.randomUUID(), "2026-11-09"), "\"comment\":\"" + markup + "\""));

		assertThat(list()).hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);
		assertThat(this.<String>read(list(), "$.reviews[0].comment")).isEqualTo(markup);
	}

	@Test
	void neverGivesTheDepartureCity(CapturedOutput output) {
		UUID id = UUID.randomUUID();
		MvcTestResult created = send(author, lens, with(valid(id, "2026-11-09"),
				"\"departureCity\":\"Hazebrouck\",\"comment\":\"Phrase reconnaissable\""));

		for (MvcTestResult result : List.of(created, list(), statistics())) {
			assertThat(result).bodyText().doesNotContain("Hazebrouck", author.toString());
		}
		assertThat(output.getAll()).contains(id.toString()).doesNotContain("Hazebrouck", "Phrase reconnaissable");
	}

	private MvcTestResult send(UUID account, UUID stadium, String body) {
		return mvc.post()
			.uri("/api/stadiums/{id}/reviews", stadium)
			.with(user(account.toString()).roles("MEMBER"))
			.with(RealCsrfToken.from(mvc))
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

	private static String valid(UUID id, String visitedOn) {
		return "{\"id\":\"%s\",\"visitedOn\":\"%s\",\"ratings\":{%s},\"costs\":{\"TICKET\":30}}".formatted(id,
				visitedOn, FIVE_RATINGS);
	}

	private static String with(String body, String fields) {
		return body.replaceFirst("\\{", "{" + fields + ",");
	}

	private MvcTestResult list() {
		return mvc.get().uri("/api/stadiums/{id}/reviews", lens).exchange();
	}

	private MvcTestResult statistics() {
		return mvc.get().uri("/api/stadiums/{id}/statistics", lens).exchange();
	}

	private int reviewCount() {
		return jdbc.sql("SELECT count(*) FROM review").query(Integer.class).single();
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
