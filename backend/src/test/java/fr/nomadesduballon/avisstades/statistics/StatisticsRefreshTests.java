package fr.nomadesduballon.avisstades.statistics;

import static fr.nomadesduballon.avisstades.reviews.Criterion.ACCESS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.EnableScenarios;
import org.springframework.modulith.test.Scenario;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.reviews.ReviewDeleted;
import fr.nomadesduballon.avisstades.reviews.ReviewFigures;
import fr.nomadesduballon.avisstades.reviews.ReviewHidden;
import fr.nomadesduballon.avisstades.reviews.ReviewPublished;
import fr.nomadesduballon.avisstades.reviews.ReviewSamples;

/**
 * When the averages are computed again.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@EnableScenarios
class StatisticsRefreshTests {

	private static final String LENS = "stade-bollaert-delelis";

	@Autowired
	JdbcClient jdbc;

	@Autowired
	StadiumStatistics statistics;

	@Autowired
	ConfigurableApplicationContext context;

	@MockitoSpyBean
	ReviewFigures figures;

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
	void refreshesOnAPublishedReview(Scenario scenario) {
		UUID review = samples.on(LENS).rated(ACCESS, 4).save();

		scenario.publish(new ReviewPublished(review, stadium))
			.andWaitForStateChange(this::reviewCount, count -> count == 1);
	}

	@Test
	void refreshesOnAHiddenReview(Scenario scenario) {
		UUID review = samples.on(LENS).rated(ACCESS, 4).save();
		statistics.recompute(stadium);
		assertThat(reviewCount()).isEqualTo(1);
		samples.hide(review);

		scenario.publish(new ReviewHidden(review, stadium))
			.andWaitForStateChange(this::reviewCount, count -> count == 0);
	}

	@Test
	void refreshesOnADeletedReview(Scenario scenario) {
		UUID review = samples.on(LENS).rated(ACCESS, 4).save();
		samples.on(LENS).rated(ACCESS, 2).save();
		statistics.recompute(stadium);
		assertThat(reviewCount()).isEqualTo(2);
		jdbc.sql("DELETE FROM review WHERE id = :id").param("id", review).update();

		scenario.publish(new ReviewDeleted(review, stadium))
			.andWaitForStateChange(this::reviewCount, count -> count == 1);
	}

	@Test
	void givesTheSameResultWhenAnEventIsReplayed(Scenario scenario) {
		ReviewPublished event = new ReviewPublished(samples.on(LENS).rated(ACCESS, 4).save(), stadium);

		scenario.publish(event).andWaitForStateChange(this::reviewCount, count -> count == 1);
		jdbc.sql("UPDATE stadium_statistics SET review_count = 99").update();
		scenario.publish(event).andWaitForStateChange(this::reviewCount, count -> count == 1);
	}

	@Test
	void keepsTheLatestAveragesWhenTwoReviewsArriveTogether() throws Exception {
		samples.on(LENS).rated(ACCESS, 4).save();
		CountDownLatch firstHasRead = new CountDownLatch(1);
		CountDownLatch secondIsDone = new CountDownLatch(1);
		AtomicBoolean first = new AtomicBoolean(true);
		doAnswer(call -> {
			Object read = call.callRealMethod();
			if (first.getAndSet(false)) {
				firstHasRead.countDown();
				secondIsDone.await(2, TimeUnit.SECONDS);
			}
			return read;
		}).when(figures).publishedFor(any());

		CompletableFuture<Void> slow = CompletableFuture.runAsync(() -> statistics.recompute(stadium));
		assertThat(firstHasRead.await(10, TimeUnit.SECONDS)).isTrue();
		samples.on(LENS).rated(ACCESS, 2).save();
		CompletableFuture<Void> quick = CompletableFuture.runAsync(() -> {
			statistics.recompute(stadium);
			secondIsDone.countDown();
		});
		CompletableFuture.allOf(slow, quick).get(30, TimeUnit.SECONDS);

		assertThat(reviewCount()).isEqualTo(2);
	}

	@Test
	void catchesUpAtStartup(Scenario scenario) {
		samples.on(LENS).rated(ACCESS, 4).save();

		scenario
			.stimulate(() -> context.publishEvent(new ApplicationReadyEvent(new SpringApplication(), new String[0],
					context, Duration.ZERO)))
			.andWaitForStateChange(this::reviewCount, count -> count == 1);
	}

	private int reviewCount() {
		return jdbc.sql("SELECT review_count FROM stadium_statistics WHERE stadium_id = :stadium")
			.param("stadium", stadium)
			.query(Integer.class)
			.optional()
			.orElse(0);
	}

}
