package fr.nomadesduballon.avisstades.reviews;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.users.AccountPseudos;

/**
 * Public list of the reviews of a stadium, and the figures given to the statistics.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class ReviewControllerTests {

	private static final String LENS = "stade-bollaert-delelis";

	private static final String MILAN = "san-siro";

	private static final Instant NOON = Instant.parse("2026-11-12T12:00:00Z");

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ReviewFigures figures;

	@MockitoSpyBean
	AccountPseudos pseudos;

	ReviewSamples samples;

	@BeforeEach
	void removeReviews() {
		samples = new ReviewSamples(jdbc);
		samples.clear();
	}

	@AfterEach
	void removeAuthor() {
		samples.clear();
		jdbc.sql("DELETE FROM user_account WHERE email = 'auteur@example.org'").update();
	}

	@Test
	void listsPublishedReviewsFromTheNewest() {
		UUID middle = samples.on(LENS).publishedAt(NOON).save();
		UUID newest = samples.on(LENS).publishedAt(NOON.plusSeconds(60)).save();
		UUID oldest = samples.on(LENS).publishedAt(NOON.minusSeconds(60)).save();
		UUID sameTime = samples.on(LENS).publishedAt(NOON).save();
		samples.on(LENS).publishedAt(NOON.plusSeconds(120)).hidden().save();
		samples.on(MILAN).save();

		List<String> ids = ids(reviews(LENS, 0));

		assertThat(ids).hasSize(4).startsWith(newest.toString()).endsWith(oldest.toString());
		assertThat(ids.subList(1, 3)).containsExactlyInAnyOrder(middle.toString(), sameTime.toString());
		assertThat(ids(reviews(LENS, 0))).isEqualTo(ids);
	}

	@Test
	void splitsTheListIntoPagesOfTen() {
		saveReviews(10);
		assertPage(0, 10, false);

		saveReviews(2);
		assertPage(0, 10, true);
		assertPage(1, 2, false);
		assertPage(2, 0, false);
		assertThat(ids(reviews(LENS, 0))).doesNotContainAnyElementsOf(ids(reviews(LENS, 1)));
	}

	@Test
	void summarisesEachReview() {
		samples.on(LENS)
			.visitedOn(LocalDate.of(2026, 11, 9))
			.publishedAt(NOON)
			.rated(Criterion.REDUCED_MOBILITY, 4)
			.rated(Criterion.ATMOSPHERE, 5)
			.rated(Criterion.COMFORT, 4)
			.spent(CostType.TRANSPORT, "60.50")
			.spent(CostType.TICKET, "22")
			.comment("Belle ambiance.")
			.save();
		samples.on(MILAN).rated(Criterion.ACCESS, 2).save();

		assertThat(reviews(LENS, 0)).bodyJson().isLenientlyEqualTo("""
				{"reviews":[{"visitedOn":"2026-11-09","publishedAt":"2026-11-12T12:00:00Z","rating":4.3,
				  "ratings":[{"criterion":"ATMOSPHERE","value":5},{"criterion":"COMFORT","value":4},
				             {"criterion":"REDUCED_MOBILITY","value":4}],
				  "totalCost":82.5,"comment":"Belle ambiance.","demo":false}],"hasMore":false}
				""");
		assertThat(this.<List<String>>read(reviews(LENS, 0), "$.reviews[0].ratings[*].criterion"))
			.containsExactly("ATMOSPHERE", "COMFORT", "REDUCED_MOBILITY");
		assertThat(reviews(MILAN, 0)).bodyJson().isLenientlyEqualTo("""
				{"reviews":[{"rating":2.0,"totalCost":null,"comment":null}]}
				""");
	}

	@Test
	void namesTheAuthorAndNothingElse() {
		UUID author = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO user_account (id, pseudo, email, password_hash, status, terms_version, terms_accepted_at,
				    created_at, verified_at)
				VALUES (:id, 'Auteur-Lens', 'auteur@example.org', '{noop}x', 'VERIFIED', '1', now(), now(), now())
				""").param("id", author).update();
		samples.on(LENS).by(author).publishedAt(NOON).save();
		UUID deleted = UUID.randomUUID();
		samples.on(LENS).by(deleted).publishedAt(NOON.minusSeconds(60)).save();

		MvcTestResult result = reviews(LENS, 0);

		assertThat(this.<List<String>>read(result, "$.reviews[*].author")).containsExactly("Auteur-Lens", null);
		assertThat(result).bodyText()
			.doesNotContain(author.toString(), deleted.toString(), "auteur@example.org", "MEMBER");
	}

	@Test
	void returnsNothingForAStadiumWithoutReview() {
		samples.on(LENS).save();

		for (UUID stadium : List.of(samples.stadiumId(MILAN), UUID.randomUUID())) {
			assertThat(mvc.get().uri("/api/stadiums/{id}/reviews", stadium)).hasStatusOk()
				.bodyJson()
				.isEqualTo("{\"reviews\":[],\"hasMore\":false}");
		}
	}

	@ParameterizedTest
	@ValueSource(strings = { "{id}/reviews?page=-1", "{id}/reviews?page=1001", "{id}/reviews?page=x",
			"pas-un-uuid/reviews" })
	void refusesAnInvalidRequest(String path) {
		assertThat(mvc.get().uri("/api/stadiums/" + path.replace("{id}", UUID.randomUUID().toString())))
			.hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.detail")
			.isEqualTo("Invalid request");
	}

	@Test
	void givesOnePublishedReview() {
		UUID stadium = samples.stadiumId(LENS);
		UUID review = samples.on(LENS).rated(Criterion.ACCESS, 3).comment("Seul").save();
		UUID hidden = samples.on(LENS).hidden().save();
		UUID elsewhere = samples.on(MILAN).save();

		assertThat(mvc.get().uri("/api/stadiums/{s}/reviews/{r}", stadium, review)).hasStatusOk()
			.bodyJson()
			.isLenientlyEqualTo("{\"id\":\"%s\",\"rating\":3.0,\"comment\":\"Seul\"}".formatted(review));
		for (UUID missing : List.of(hidden, elsewhere, UUID.randomUUID())) {
			assertThat(mvc.get().uri("/api/stadiums/{s}/reviews/{r}", stadium, missing)).hasStatus(HttpStatus.NOT_FOUND);
		}
		assertThat(mvc.get().uri("/api/stadiums/{s}/reviews/pas-un-uuid", stadium)).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void givesTheTransport() {
		samples.on(LENS).publishedAt(NOON).transport(TransportMode.SUPPORTER_COACH).from("Lille").save();
		samples.on(LENS).publishedAt(NOON.minusSeconds(60)).save();

		MvcTestResult result = reviews(LENS, 0);

		assertThat(this.<List<String>>read(result, "$.reviews[*].transport")).containsExactly("SUPPORTER_COACH", null);
		assertThat(result).bodyText().doesNotContain("Lille");
	}

	@Test
	void readsAPageFromASingleInstant() {
		UUID review = samples.on(LENS).rated(Criterion.ACCESS, 3).save();
		doAnswer(call -> {
			CompletableFuture
				.runAsync(() -> jdbc.sql("DELETE FROM review WHERE id = :id").param("id", review).update())
				.get(5, TimeUnit.SECONDS);
			return call.callRealMethod();
		}).when(pseudos).of(any());

		assertThat(reviews(LENS, 0)).hasStatusOk()
			.bodyJson()
			.isLenientlyEqualTo("{\"reviews\":[{\"id\":\"%s\",\"rating\":3.0}]}".formatted(review));
	}

	@Test
	void givesTheFiguresOfPublishedReviewsOnly() {
		samples.on(LENS).rated(Criterion.ACCESS, 3).spent(CostType.FOOD, "12.50").save();
		samples.on(LENS).save();
		samples.on(LENS).rated(Criterion.ACCESS, 1).hidden().save();
		samples.on(MILAN).hidden().save();

		assertThat(figures.publishedFor(samples.stadiumId(LENS))).containsExactlyInAnyOrder(
				new ReviewFigures.Figures(Map.of(Criterion.ACCESS, 3), Map.of(CostType.FOOD, new BigDecimal("12.50"))),
				new ReviewFigures.Figures(Map.of(), Map.of()));
		assertThat(figures.reviewedStadiums()).containsExactly(samples.stadiumId(LENS));
	}

	private void saveReviews(int count) {
		for (int i = 0; i < count; i++) {
			samples.on(LENS).publishedAt(NOON.plusSeconds(i)).save();
		}
	}

	private void assertPage(int page, int size, boolean hasMore) {
		MvcTestResult result = reviews(LENS, page);
		assertThat(ids(result)).hasSize(size);
		assertThat(this.<Boolean>read(result, "$.hasMore")).isEqualTo(hasMore);
	}

	private MvcTestResult reviews(String slug, int page) {
		MvcTestResult result = mvc.get()
			.uri("/api/stadiums/{id}/reviews?page={page}", samples.stadiumId(slug), page)
			.exchange();
		assertThat(result).hasStatusOk();
		return result;
	}

	private List<String> ids(MvcTestResult result) {
		return read(result, "$.reviews[*].id");
	}

	private <T> T read(MvcTestResult result, String path) {
		try {
			return JsonPath.read(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8), path);
		}
		catch (java.io.UnsupportedEncodingException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
