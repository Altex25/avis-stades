package fr.nomadesduballon.avisstades.reviews;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.util.List;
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
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.support.TransactionTemplate;

import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.reviews.ReviewModeration.ModeratedReview;

/**
 * What the moderation may do with a review.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@RecordApplicationEvents
class ReviewModerationTests {

	private static final String LENS = "stade-bollaert-delelis";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ReviewModeration moderation;

	@Autowired
	TransactionTemplate transaction;

	@Autowired
	ApplicationEvents events;

	ReviewSamples samples;

	UUID stadium;

	@BeforeEach
	@AfterEach
	void removeReviews() {
		samples = new ReviewSamples(jdbc);
		samples.clear();
		stadium = samples.stadiumId(LENS);
	}

	@Test
	void hidesAndRestoresAReview() {
		UUID review = samples.on(LENS).rated(Criterion.ACCESS, 1).save();
		samples.on(LENS).rated(Criterion.ACCESS, 5).save();

		assertThat(hide(review)).isTrue();

		assertThat(mvc.get().uri("/api/stadiums/{s}/reviews/{r}", stadium, review)).hasStatus(HttpStatus.NOT_FOUND);
		await().atMost(10, SECONDS).untilAsserted(() -> assertRating("5.0", 1));

		assertThat(transaction.<Boolean>execute(status -> moderation.restore(review))).isTrue();

		assertThat(mvc.get().uri("/api/stadiums/{s}/reviews/{r}", stadium, review)).hasStatusOk();
		await().atMost(10, SECONDS).untilAsserted(() -> assertRating("3.0", 2));
	}

	@Test
	void announcesNothingWhenNothingChanges() {
		UUID review = samples.on(LENS).save();

		assertThat(transaction.<Boolean>execute(status -> moderation.restore(review))).isFalse();
		assertThat(hide(review)).isTrue();
		assertThat(hide(review)).isFalse();
		assertThat(hide(UUID.randomUUID())).isFalse();

		assertThat(events.stream(ReviewHidden.class)).containsExactly(new ReviewHidden(review, stadium));
		assertThat(events.stream(ReviewPublished.class)).isEmpty();
	}

	@Test
	void givesHiddenReviewsWithoutTheDepartureCity() {
		UUID author = samples.account();
		UUID hidden = samples.on(LENS).by(author).from("Hazebrouck").comment("Texte").hidden().save();
		UUID shown = samples.on(LENS).save();

		List<ModeratedReview> found = moderation.find(List.of(hidden, shown, UUID.randomUUID()));

		assertThat(found).hasSize(2);
		assertThat(found).filteredOn(ModeratedReview::hidden).singleElement().satisfies(review -> {
			assertThat(review.content().id()).isEqualTo(hidden);
			assertThat(review.content().comment()).isEqualTo("Texte");
			assertThat(review.authorId()).isEqualTo(author);
			assertThat(review.stadiumId()).isEqualTo(stadium);
			assertThat(review.toString()).doesNotContain("Hazebrouck");
		});
		assertThat(moderation.find(List.of())).isEmpty();
	}

	private boolean hide(UUID review) {
		return transaction.<Boolean>execute(status -> moderation.hide(review));
	}

	private void assertRating(String rating, int count) {
		assertThat(mvc.get().uri("/api/stadiums/{s}/statistics", stadium)).bodyJson()
			.isLenientlyEqualTo("{\"rating\":%s,\"reviewCount\":%d}".formatted(rating, count));
	}

}
