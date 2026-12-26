package fr.nomadesduballon.avisstades.reviews;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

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
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.users.AccountDeleted;
import fr.nomadesduballon.avisstades.users.AccountPseudos;

/**
 * Reviews disappear with the account of their author, even when its deletion was not heard.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@EnableScenarios
@RecordApplicationEvents
class ReviewErasureTests {

	private static final String LENS = "stade-bollaert-delelis";

	private static final String MILAN = "san-siro";

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ReviewErasure erasure;

	@Autowired
	ConfigurableApplicationContext context;

	@Autowired
	ApplicationEvents events;

	@MockitoSpyBean
	AccountPseudos pseudos;

	ReviewSamples samples;

	@BeforeEach
	@AfterEach
	void removeReviews() {
		samples = new ReviewSamples(jdbc);
		samples.clear();
	}

	@Test
	void erasesTheReviewsOfADeletedAccount(Scenario scenario) {
		UUID author = samples.account();
		samples.on(LENS).by(author).rated(Criterion.ACCESS, 4).spent(CostType.FOOD, "10").save();
		samples.on(LENS).by(author).visitedOn(LocalDate.of(2026, 10, 1)).hidden().save();
		samples.on(MILAN).by(author).save();
		UUID other = samples.on(LENS).rated(Criterion.ACCESS, 2).spent(CostType.FOOD, "5").save();

		scenario.publish(new AccountDeleted(author, Instant.now()))
			.andWaitForStateChange(this::reviews, left -> left.size() == 1);

		assertThat(reviews()).containsExactly(other);
		assertThat(jdbc.sql("SELECT review_id FROM review_rating").query(UUID.class).list()).containsExactly(other);
		assertThat(jdbc.sql("SELECT review_id FROM review_cost").query(UUID.class).list()).containsExactly(other);
	}

	@Test
	void announcesEachErasedReview() {
		UUID author = samples.account();
		UUID first = samples.on(LENS).by(author).save();
		UUID second = samples.on(MILAN).by(author).save();

		erasure.eraseReviewsOf(author);

		assertThat(events.stream(ReviewDeleted.class)).containsExactlyInAnyOrder(
				new ReviewDeleted(first, samples.stadiumId(LENS)), new ReviewDeleted(second, samples.stadiumId(MILAN)));
	}

	@Test
	void erasesReviewsWithoutAccount() {
		samples.on(LENS).by(UUID.randomUUID()).save();
		samples.on(LENS).by(UUID.randomUUID()).save();
		UUID kept = samples.on(LENS).save();

		erasure.eraseOrphans();

		assertThat(reviews()).containsExactly(kept);
	}

	@Test
	void erasesNothingWhenAccountsCannotBeRead() {
		samples.on(LENS).by(UUID.randomUUID()).save();
		UUID kept = samples.on(LENS).save();
		doThrow(new IllegalStateException("Accounts unavailable")).when(pseudos).of(any());

		assertThatNoException().isThrownBy(erasure::eraseOrphans);

		assertThat(reviews()).hasSize(2).contains(kept);
	}

	@Test
	void erasesNothingWhenNoAuthorHasAnAccount() {
		samples.on(LENS).by(UUID.randomUUID()).save();
		samples.on(MILAN).by(UUID.randomUUID()).save();

		erasure.eraseOrphans();

		assertThat(reviews()).hasSize(2);
	}

	@Test
	void goesOnWhenOneErasureFails() {
		samples.on(MILAN).save();
		UUID stubborn = UUID.randomUUID();
		samples.on(LENS).by(stubborn).save();
		for (int other = 0; other < 5; other++) {
			samples.on(LENS).by(UUID.randomUUID()).save();
		}
		jdbc.sql("CREATE FUNCTION refuse_erasure() RETURNS trigger LANGUAGE plpgsql AS "
				+ "'BEGIN RAISE EXCEPTION ''refused''; END'")
			.update();
		jdbc.sql("CREATE TRIGGER refuse_erasure BEFORE DELETE ON review FOR EACH ROW WHEN (OLD.author_id = '" + stubborn
				+ "') EXECUTE FUNCTION refuse_erasure()")
			.update();
		try {
			assertThatNoException().isThrownBy(erasure::eraseOrphans);

			assertThat(reviews()).hasSize(2);
		}
		finally {
			jdbc.sql("DROP FUNCTION refuse_erasure CASCADE").update();
		}
	}

	@Test
	void catchesUpAtStartup() {
		samples.on(LENS).by(UUID.randomUUID()).save();
		UUID kept = samples.on(MILAN).save();

		start();

		assertThat(reviews()).containsExactly(kept);
	}

	@Test
	void startsEvenWhenTheCatchUpFails() {
		samples.on(LENS).save();
		doThrow(new IllegalStateException("Accounts unavailable")).when(pseudos).of(any());

		assertThatNoException().isThrownBy(this::start);
	}

	private void start() {
		context.publishEvent(new ApplicationReadyEvent(new SpringApplication(), new String[0], context, Duration.ZERO));
	}

	private List<UUID> reviews() {
		return jdbc.sql("SELECT id FROM review").query(UUID.class).list();
	}

}
