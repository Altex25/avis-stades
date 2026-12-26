package fr.nomadesduballon.avisstades.reviews;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import fr.nomadesduballon.avisstades.GarageConfiguration;
import fr.nomadesduballon.avisstades.RealCsrfToken;
import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.photos.JpegSamples;
import fr.nomadesduballon.avisstades.photos.PhotoStore;
import fr.nomadesduballon.avisstades.reviews.NewReview.Caption;

/**
 * Reviews of the signed-in account, from the request to the database.
 */
@Import({ TestcontainersConfiguration.class, GarageConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
@RecordApplicationEvents
@ExtendWith(OutputCaptureExtension.class)
class MyReviewsTests {

	private static final String LENS = "stade-bollaert-delelis";

	private static final String MILAN = "san-siro";

	private static final Instant MONDAY = Instant.parse("2026-12-21T10:00:00Z");

	@Autowired
	MockMvcTester mvc;

	@MockitoSpyBean
	JdbcClient jdbc;

	@Autowired
	ApplicationEvents events;

	@Autowired
	ReviewPhotos photos;

	@MockitoSpyBean
	PhotoStore store;

	@MockitoSpyBean
	NewReviews newReviews;

	ReviewSamples samples;

	UUID marc;

	@BeforeEach
	void createAuthor() {
		samples = new ReviewSamples(jdbc);
		samples.clear();
		marc = samples.account();
	}

	@AfterEach
	void removeReviews() {
		samples.clear();
	}

	@Test
	void listsOwnReviewsFromTheLatest() {
		UUID first = samples.on(LENS).by(marc).publishedAt(MONDAY).rated(Criterion.ACCESS, 4).spent(CostType.FOOD, "12.50")
			.comment("Belle ambiance").transport(TransportMode.TRAIN).from("Lille").save();
		UUID last = samples.on(MILAN).by(marc).publishedAt(MONDAY.plusSeconds(60)).hidden().save();

		MvcTestResult list = list(marc, "");

		assertThat(list).hasStatus(HttpStatus.OK).bodyJson().isLenientlyEqualTo("""
				{"total":2,"hasMore":false,"reviews":[
				 {"id":"%s","stadium":{"slug":"san-siro","name":"San Siro"},"hidden":true,"departureCity":null,"hiding":null},
				 {"id":"%s","stadium":{"slug":"stade-bollaert-delelis","name":"Stade Bollaert-Delelis"},"hidden":false,
				  "visitedOn":"2026-11-09","publishedAt":"2026-12-21T10:00:00Z","rating":4.0,"totalCost":12.50,
				  "comment":"Belle ambiance","transport":"TRAIN","departureCity":"Lille","hiding":null}]}
				""".formatted(last, first));
	}

	@Test
	void givesTheReasonOfAHiddenReviewWithoutTheModerator() {
		UUID review = samples.on(LENS).by(marc).hidden().save();
		UUID moderator = samples.account();
		decide(review, moderator, "KEPT", null, null, MONDAY);
		decide(review, moderator, "HIDDEN", "OFFENSIVE", "Insulte le personnel.", MONDAY.plusSeconds(60));

		MvcTestResult hidden = list(marc, "");

		assertThat(hidden).bodyJson().isLenientlyEqualTo("""
				{"reviews":[{"hidden":true,"hiding":{"decidedAt":"2026-12-21T10:01:00Z","ground":"OFFENSIVE",
				  "statement":"Insulte le personnel."}}]}""");
		assertThat(body(hidden)).doesNotContain(moderator.toString(), pseudo(moderator));

		jdbc.sql("UPDATE review SET status = 'PUBLISHED' WHERE id = :id").param("id", review).update();
		decide(review, moderator, "RESTORED", null, "Erreur.", MONDAY.plusSeconds(120));
		assertThat(list(marc, "")).bodyJson().isLenientlyEqualTo("{\"reviews\":[{\"hidden\":false,\"hiding\":null}]}");
	}

	@Test
	void neverTellsThatAReviewIsReported() {
		UUID review = samples.on(LENS).by(marc).save();
		String before = body(list(marc, ""));

		report(review);

		assertThat(body(list(marc, ""))).isEqualTo(before);
	}

	@Test
	void neverListsTheReviewsOfSomeoneElse() {
		UUID other = samples.account();
		samples.on(LENS).by(other).save();

		assertThat(list(marc, "?author=" + other + "&account=" + other)).bodyJson()
			.isLenientlyEqualTo("{\"total\":0,\"hasMore\":false,\"reviews\":[]}");
	}

	@Test
	void continuesAfterTheReviewsAlreadyShown() {
		List<String> expected = new ArrayList<>();
		for (int day = 0; day < 45; day++) {
			expected.addFirst(samples.on(LENS).by(marc).visitedOn(LocalDate.of(2026, 1, 1).plusDays(day))
				.publishedAt(MONDAY.plusSeconds(day)).save().toString());
		}

		assertThat(ids(list(marc, ""))).isEqualTo(expected.subList(0, 20));
		assertThat(ids(list(marc, "?offset=20"))).isEqualTo(expected.subList(20, 40));
		assertThat(list(marc, "?offset=40")).bodyJson().isLenientlyEqualTo("{\"total\":45,\"hasMore\":false}");
		assertThat(ids(list(marc, "?offset=40"))).isEqualTo(expected.subList(40, 45));

		delete(marc, UUID.fromString(expected.get(3)));
		assertThat(ids(list(marc, "?offset=19"))).isEqualTo(expected.subList(20, 40));
	}

	@ParameterizedTest
	@ValueSource(strings = { "-1", "10001", "abc" })
	void refusesAnOffsetOutOfRange(String offset) {
		assertThat(list(marc, "?offset=" + offset)).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void readsTheListWithAFixedNumberOfQueries() {
		samples.on(LENS).by(marc).hidden().save();
		int forOne = queriesOfAList();
		for (int day = 1; day < 20; day++) {
			samples.on(day % 2 == 0 ? LENS : MILAN).by(marc).visitedOn(LocalDate.of(2026, 1, day)).hidden().save();
		}

		assertThat(queriesOfAList()).isEqualTo(forOne);
	}

	@Test
	void showsThePhotosOfAHiddenReviewToItsAuthorOnly() {
		UUID review = samples.on(LENS).by(marc).hidden().save();
		UUID photo = withPhoto(review);
		String address = "/api/account/reviews/%s/photos/%s".formatted(review, photo);

		assertThat(mvc.get().uri(address).with(user(marc.toString()).roles("MEMBER"))).hasStatus(HttpStatus.FOUND)
			.headers()
			.hasHeaderSatisfying("Location", value -> assertThat(value.getFirst()).contains(photo + "/large.webp"));
		assertThat(mvc.get().uri(address).with(user(samples.account().toString()).roles("MEMBER")))
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.get().uri(address)).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void deletesOwnReviewWithItsPhotosAndAverages(CapturedOutput output) {
		UUID review = samples.on(LENS).by(marc).rated(Criterion.ACCESS, 4).spent(CostType.FOOD, "10").comment("À oublier")
			.from("Lille").save();
		samples.on(LENS).rated(Criterion.ACCESS, 2).save();
		UUID photo = withPhoto(review);

		assertThat(delete(marc, review)).hasStatus(HttpStatus.NO_CONTENT);

		for (String table : List.of("review_rating", "review_cost", "review_photo")) {
			assertThat(jdbc.sql("SELECT count(*) FROM " + table + " WHERE review_id = :id").param("id", review)
				.query(Integer.class).single()).as(table).isZero();
		}
		assertThat(events.stream(ReviewDeleted.class)).containsExactly(
				new ReviewDeleted(review, samples.stadiumId(LENS)));
		verify(store).discard(List.of(photo));
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(mvc.get()
			.uri("/api/stadiums/{id}/statistics", samples.stadiumId(LENS))).bodyJson()
			.isLenientlyEqualTo("{\"reviewCount\":1,\"rating\":2.0}"));
		assertThat(output.getAll()).contains("Review " + review + " deleted by its author " + marc)
			.doesNotContain("À oublier", "Lille");
	}

	@Test
	void deletesAHiddenReviewAndAllowsAnotherOnTheSameVisit() {
		UUID review = samples.on(LENS).by(marc).hidden().save();

		assertThat(delete(marc, review)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(delete(marc, review)).hasStatus(HttpStatus.NOT_FOUND);

		assertThat(submit(UUID.randomUUID())).hasStatus(HttpStatus.CREATED);
	}

	@Test
	void answersAsUnknownForTheReviewOfSomeoneElse() {
		UUID review = samples.on(LENS).save();
		withPhoto(review);

		MvcTestResult ofSomeoneElse = delete(marc, review);
		MvcTestResult unknown = delete(marc, UUID.randomUUID());

		assertThat(ofSomeoneElse).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(body(ofSomeoneElse).replace(review.toString(), "")).isEqualTo(
				body(unknown).replaceAll("[0-9a-f]{8}-[0-9a-f-]{27}", ""));
		assertThat(jdbc.sql("SELECT count(*) FROM review").query(Integer.class).single()).isEqualTo(1);
		verify(store, never()).discard(any());
		assertThat(mvc.delete().uri("/api/account/reviews/abc").with(user(marc.toString()).roles("MEMBER"))
			.with(RealCsrfToken.from(mvc))).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void refusesAVisitorAndARequestWithoutCsrfToken() {
		UUID review = samples.on(LENS).by(marc).save();

		assertThat(mvc.get().uri("/api/account/reviews")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mvc.delete().uri("/api/account/reviews/{id}", review).with(RealCsrfToken.from(mvc)))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mvc.delete().uri("/api/account/reviews/{id}", review).with(user(marc.toString()).roles("MEMBER")))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(jdbc.sql("SELECT count(*) FROM review").query(Integer.class).single()).isEqualTo(1);
	}

	@Test
	void erasesTheReportsAndTheStatementOfADeletedReview() {
		UUID review = samples.on(LENS).by(marc).hidden().save();
		decide(review, samples.account(), "HIDDEN", "FAKE", "Visite impossible.", MONDAY);
		report(review);

		delete(marc, review);

		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			assertThat(jdbc.sql("SELECT count(*) FROM report").query(Integer.class).single()).isZero();
			assertThat(jdbc.sql("SELECT erased AND statement IS NULL FROM moderation_decision").query(Boolean.class).single())
				.isTrue();
		});
	}

	@Test
	void answersARepeatedSubmissionDuringADeletion() {
		UUID review = UUID.randomUUID();
		assertThat(submit(review)).hasStatus(HttpStatus.CREATED);
		doAnswer(call -> {
			Object author = call.callRealMethod();
			CompletableFuture.runAsync(() -> jdbc.sql("DELETE FROM review WHERE id = :id").param("id", review).update())
				.join();
			return author;
		}).when(newReviews).authorOf(review);

		assertThat(submit(review)).hasStatus(HttpStatus.OK);
	}

	private MvcTestResult submit(UUID id) {
		return mvc.post()
			.uri("/api/stadiums/{id}/reviews", samples.stadiumId(LENS))
			.with(user(marc.toString()).roles("MEMBER"))
			.with(RealCsrfToken.from(mvc))
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"id":"%s","visitedOn":"2026-11-09","costs":{"TICKET":30},"ratings":{"ATMOSPHERE":5,"CATERING":3,
					 "ACCESS":4,"COMFORT":4,"VALUE_FOR_MONEY":4}}""".formatted(id))
			.exchange();
	}

	private MvcTestResult list(UUID account, String query) {
		return mvc.get().uri("/api/account/reviews" + query).with(user(account.toString()).roles("MEMBER")).exchange();
	}

	private MvcTestResult delete(UUID account, UUID review) {
		return mvc.delete()
			.uri("/api/account/reviews/{id}", review)
			.with(user(account.toString()).roles("MEMBER"))
			.with(RealCsrfToken.from(mvc))
			.exchange();
	}

	private int queriesOfAList() {
		clearInvocations(jdbc);
		assertThat(list(marc, "")).hasStatus(HttpStatus.OK);
		verify(jdbc, atLeastOnce()).sql(anyString());
		return mockingDetails(jdbc).getInvocations().size();
	}

	private UUID withPhoto(UUID review) {
		PhotoStore.StoredPhoto photo = store.store(JpegSamples.jpeg(300, 200));
		photos.insert(review, List.of(photo), List.of(new Caption(null)));
		return photo.key();
	}

	private void decide(UUID review, UUID moderator, String outcome, String ground, String statement, Instant at) {
		jdbc.sql("""
				INSERT INTO moderation_decision (id, review_id, stadium_id, moderator_id, outcome, ground, statement, decided_at)
				SELECT gen_random_uuid(), id, stadium_id, :moderator, :outcome, :ground, :statement, CAST(:at AS timestamptz)
				FROM review WHERE id = :review
				""")
			.param("review", review)
			.param("moderator", moderator)
			.param("outcome", outcome)
			.param("ground", ground)
			.param("statement", statement)
			.param("at", at.toString())
			.update();
	}

	private void report(UUID review) {
		jdbc.sql("""
				INSERT INTO report (id, review_id, reporter_id, reason, status, created_at)
				VALUES (gen_random_uuid(), :review, :reporter, 'FAKE', 'PENDING', now())
				""").param("review", review).param("reporter", samples.account()).update();
	}

	private String pseudo(UUID account) {
		return jdbc.sql("SELECT pseudo FROM user_account WHERE id = :id").param("id", account).query(String.class).single();
	}

	private static List<String> ids(MvcTestResult result) {
		return JsonPath.read(body(result), "$.reviews[*].id");
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		}
		catch (UnsupportedEncodingException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
