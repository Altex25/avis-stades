package fr.nomadesduballon.avisstades.statistics;

import static fr.nomadesduballon.avisstades.reviews.CostType.LODGING;
import static fr.nomadesduballon.avisstades.reviews.CostType.TICKET;
import static fr.nomadesduballon.avisstades.reviews.CostType.TRANSPORT;
import static fr.nomadesduballon.avisstades.reviews.Criterion.ACCESS;
import static fr.nomadesduballon.avisstades.reviews.Criterion.ATMOSPHERE;
import static fr.nomadesduballon.avisstades.reviews.Criterion.REDUCED_MOBILITY;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.reviews.Criterion;
import fr.nomadesduballon.avisstades.reviews.ReviewSamples;

/**
 * Rules of calculation of the averages, read through the public API.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class StadiumStatisticsTests {

	private static final String LENS = "stade-bollaert-delelis";

	private static final String EMPTY = """
			{"reviewCount":0,"rating":null,"costs":null,"ratings":[
			  {"criterion":"ATMOSPHERE","average":null,"count":0},{"criterion":"CATERING","average":null,"count":0},
			  {"criterion":"ACCESS","average":null,"count":0},{"criterion":"COMFORT","average":null,"count":0},
			  {"criterion":"VALUE_FOR_MONEY","average":null,"count":0},
			  {"criterion":"REDUCED_MOBILITY","average":null,"count":0}]}
			""";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	StadiumStatistics statistics;

	ReviewSamples samples;

	@BeforeEach
	@AfterEach
	void removeReviews() {
		samples = new ReviewSamples(jdbc);
		samples.clear();
	}

	@Test
	void averagesEachCriterionOverTheReviewsThatRateIt() {
		samples.on(LENS).rated(REDUCED_MOBILITY, 4).rated(ATMOSPHERE, 5).save();
		samples.on(LENS).rated(REDUCED_MOBILITY, 3).rated(ATMOSPHERE, 5).save();
		samples.on(LENS).rated(ATMOSPHERE, 5).save();

		assertThat(recomputed()).bodyJson().isLenientlyEqualTo("""
				{"reviewCount":3,"ratings":[
				  {"criterion":"ATMOSPHERE","average":5.0,"count":3},{"criterion":"CATERING","average":null,"count":0},
				  {"criterion":"ACCESS","average":null,"count":0},{"criterion":"COMFORT","average":null,"count":0},
				  {"criterion":"VALUE_FOR_MONEY","average":null,"count":0},
				  {"criterion":"REDUCED_MOBILITY","average":3.5,"count":2}]}
				""");
	}

	@Test
	void averagesTheRatingsOfReviews() {
		samples.on(LENS).rated(ATMOSPHERE, 5).save();
		ReviewSamples.Sample complete = samples.on(LENS);
		for (Criterion criterion : Criterion.values()) {
			complete.rated(criterion, 2);
		}
		complete.save();

		assertThat(recomputed()).bodyJson().extractingPath("$.rating").isEqualTo(3.5);
	}

	@Test
	void countsAnEmptyCostAsZero() {
		samples.on(LENS).spent(TRANSPORT, "60").spent(TICKET, "20").save();
		samples.on(LENS).spent(TRANSPORT, "30").save();

		assertThat(recomputed()).bodyJson().isLenientlyEqualTo(costs(2));
	}

	@Test
	void leavesReviewsWithoutCostOut() {
		assertThat(recomputed()).bodyJson().extractingPath("$.costs").isNull();

		samples.on(LENS).rated(ACCESS, 3).save();
		assertThat(recomputed()).bodyJson().extractingPath("$.costs").isNull();

		samples.on(LENS).spent(TRANSPORT, "60").spent(TICKET, "20").save();
		samples.on(LENS).spent(TRANSPORT, "30").save();
		assertThat(recomputed()).bodyJson().isLenientlyEqualTo(costs(2));

		samples.on(LENS).spent(LODGING, "0").save();
		assertThat(recomputed()).bodyJson().isLenientlyEqualTo("{\"costs\":{\"reviewCount\":3,\"total\":37}}");
	}

	@Test
	void roundsOnceInTheAnswer() {
		samples.on(LENS).rated(ACCESS, 5).spent(TRANSPORT, "10").save();
		samples.on(LENS).rated(ACCESS, 4).spent(TRANSPORT, "11").save();
		samples.on(LENS).rated(ACCESS, 4).save();
		samples.on(LENS).rated(ACCESS, 4).save();

		MvcTestResult result = recomputed();

		assertThat(result).bodyJson().extractingPath("$.rating").isEqualTo(4.3);
		assertThat(result).bodyJson().extractingPath("$.ratings[2].average").isEqualTo(4.3);
		assertThat(result).bodyJson().extractingPath("$.costs.total").isEqualTo(11);
	}

	@Test
	void keepsExactHalvesWhenReviewsHaveRecurringDecimals() {
		samples.on(LENS).rated(ATMOSPHERE, 5).rated(ACCESS, 4).rated(REDUCED_MOBILITY, 4).save();
		ReviewSamples.Sample complete = samples.on(LENS);
		for (Criterion criterion : Criterion.values()) {
			complete.rated(criterion, criterion == ATMOSPHERE ? 5 : 4);
		}
		complete.save();

		assertThat(recomputed()).bodyJson().extractingPath("$.rating").isEqualTo(4.3);
	}

	@Test
	void ignoresHiddenReviews() {
		samples.on(LENS).rated(ACCESS, 5).spent(TRANSPORT, "10").save();
		samples.on(LENS).rated(ACCESS, 1).spent(TRANSPORT, "500").hidden().save();

		assertThat(recomputed()).bodyJson()
			.isLenientlyEqualTo("{\"reviewCount\":1,\"rating\":5.0,\"costs\":{\"reviewCount\":1,\"total\":10}}");
	}

	@Test
	void forgetsAStadiumWhoseReviewsAreAllHidden() {
		UUID review = samples.on(LENS).rated(ACCESS, 5).save();
		assertThat(recomputed()).bodyJson().extractingPath("$.reviewCount").isEqualTo(1);
		samples.hide(review);

		statistics.recomputeAll();

		assertThat(read(samples.stadiumId(LENS))).bodyJson().isStrictlyEqualTo(EMPTY);
	}

	@Test
	void answersZeroForAStadiumWithoutReview() {
		assertThat(read(samples.stadiumId(LENS))).hasStatusOk().bodyJson().isStrictlyEqualTo(EMPTY);
		assertThat(read(UUID.randomUUID())).hasStatusOk().bodyJson().isStrictlyEqualTo(EMPTY);
		assertThat(mvc.get().uri("/api/stadiums/pas-un-uuid/statistics")).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.detail")
			.isEqualTo("Invalid request");
	}

	private static String costs(int reviewCount) {
		return """
				{"costs":{"reviewCount":%d,"total":55,"items":[
				  {"type":"TRANSPORT","average":45},{"type":"TICKET","average":10},{"type":"LODGING","average":0},
				  {"type":"FOOD","average":0},{"type":"OTHER","average":0}]}}
				""".formatted(reviewCount);
	}

	private MvcTestResult recomputed() {
		UUID stadium = samples.stadiumId(LENS);
		statistics.recompute(stadium);
		return read(stadium);
	}

	private MvcTestResult read(UUID stadium) {
		return mvc.get().uri("/api/stadiums/{id}/statistics", stadium).exchange();
	}

}
