package fr.nomadesduballon.avisstades.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.time.Duration;
import java.time.Instant;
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

import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.reviews.ReviewDeleted;
import fr.nomadesduballon.avisstades.reviews.ReviewDirectory;
import fr.nomadesduballon.avisstades.reviews.ReviewSamples;
import fr.nomadesduballon.avisstades.users.AccountDeleted;
import fr.nomadesduballon.avisstades.users.AccountPseudos;

/**
 * What happens to reports when the account that sent them, or the reported review, disappears.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@EnableScenarios
class ReportCleanupTests {

	private static final String LENS = "stade-bollaert-delelis";

	@Autowired
	JdbcClient jdbc;

	@MockitoSpyBean
	Reports reports;

	@Autowired
	ReportCleanup cleanup;

	@Autowired
	ReportHandling handling;

	@Autowired
	ConfigurableApplicationContext context;

	@MockitoSpyBean
	AccountPseudos accounts;

	@MockitoSpyBean
	ReviewDirectory reviews;

	ReviewSamples samples;

	@BeforeEach
	@AfterEach
	void removeReviews() {
		samples = new ReviewSamples(jdbc);
		samples.clear();
	}

	@Test
	void forgetsWhoReportedWhenTheAccountIsDeleted(Scenario scenario) {
		UUID review = samples.on(LENS).save();
		UUID reporter = samples.account();
		UUID other = samples.account();
		report(review, reporter, "Copié");
		report(review, other, null);

		scenario.publish(new AccountDeleted(reporter, Instant.now()))
			.andWaitForStateChange(this::reporters, left -> left.equals(List.of(other)));

		assertThat(jdbc.sql("SELECT reason || '/' || details || '/' || status FROM report WHERE reporter_id IS NULL")
			.query(String.class)
			.list()).containsExactly("OTHER/Copié/PENDING");
		cleanup.forget(other);
		assertThat(count()).isEqualTo(2);
	}

	@Test
	void erasesTheReportsOfAnErasedReview(Scenario scenario) {
		UUID erased = samples.on(LENS).save();
		UUID kept = samples.on(LENS).save();
		UUID reporter = samples.account();
		report(erased, reporter, null);
		report(kept, reporter, null);

		scenario.publish(new ReviewDeleted(erased, samples.stadiumId(LENS)))
			.andWaitForStateChange(this::count, left -> left == 1);

		assertThat(jdbc.sql("SELECT review_id FROM report").query(UUID.class).single()).isEqualTo(kept);
	}

	@Test
	void catchesUpWithoutEvents() {
		UUID review = samples.on(LENS).save();
		UUID hidden = samples.on(LENS).hidden().save();
		UUID reporter = samples.account();
		report(review, UUID.randomUUID(), null);
		report(UUID.randomUUID(), reporter, null);
		report(hidden, reporter, null);

		start();

		assertThat(jdbc.sql("SELECT review_id FROM report").query(UUID.class).list())
			.containsExactlyInAnyOrder(review, hidden);
		assertThat(reporters()).containsExactly(reporter);
	}

	@Test
	void forgetsTheModeratorWhenTheAccountIsDeleted(Scenario scenario) {
		UUID moderator = samples.account();
		UUID colleague = samples.account();
		decide(samples.on(LENS).save(), moderator);
		decide(samples.on(LENS).save(), colleague);

		scenario.publish(new AccountDeleted(moderator, Instant.now()))
			.andWaitForStateChange(this::moderators, left -> left.equals(List.of(colleague)));

		assertThat(jdbc.sql("SELECT count(*) FROM moderation_decision WHERE statement = 'Faux'")
			.query(Integer.class)
			.single()).isEqualTo(2);
	}

	@Test
	void erasesTheStatementsOfAnErasedReview(Scenario scenario) {
		UUID erased = samples.on(LENS).save();
		decide(erased, samples.account());
		decide(samples.on(LENS).save(), samples.account());

		scenario.publish(new ReviewDeleted(erased, samples.stadiumId(LENS)))
			.andWaitForStateChange(this::statements, left -> left == 1);

		assertThat(jdbc.sql("SELECT review_id FROM moderation_decision WHERE erased AND statement IS NULL")
			.query(UUID.class)
			.single()).isEqualTo(erased);
		assertThat(count()).isEqualTo(1);
	}

	@Test
	void catchesUpOnDecisionsWithoutEvents() {
		UUID review = samples.on(LENS).save();
		decide(review, samples.account());
		jdbc.sql("DELETE FROM review").update();
		jdbc.sql("DELETE FROM user_account WHERE email LIKE '%@sample.invalid'").update();
		doThrow(new IllegalStateException("Unavailable")).when(accounts).of(any());
		doThrow(new IllegalStateException("Unavailable")).when(reviews).existing(any());

		start();
		assertThat(statements()).isEqualTo(1);
		assertThat(moderators()).hasSize(1);

		org.mockito.Mockito.reset(accounts, reviews);
		start();
		assertThat(statements()).isZero();
		assertThat(moderators()).isEmpty();
	}

	private void decide(UUID review, UUID moderator) {
		report(review, samples.account(), null);
		handling.decide(moderator, review,
				new DecisionSubmission(DecisionOutcome.HIDDEN, ReportReason.FAKE, "Faux", 1, null));
	}

	private List<UUID> moderators() {
		return jdbc.sql("SELECT moderator_id FROM moderation_decision WHERE moderator_id IS NOT NULL")
			.query(UUID.class)
			.list();
	}

	private int statements() {
		return jdbc.sql("SELECT count(*) FROM moderation_decision WHERE statement IS NOT NULL AND NOT erased")
			.query(Integer.class)
			.single();
	}

	@Test
	void goesOnWhenOneFails() {
		UUID stubborn = UUID.randomUUID();
		report(stubborn, samples.account(), null);
		for (int other = 0; other < 5; other++) {
			report(UUID.randomUUID(), samples.account(), null);
		}
		doThrow(new IllegalStateException("Refused")).when(reports).eraseAbout(stubborn);

		assertThatNoException().isThrownBy(this::start);

		assertThat(jdbc.sql("SELECT review_id FROM report").query(UUID.class).list()).containsExactly(stubborn);
	}

	@Test
	void changesNothingWhenAccountsOrReviewsCannotBeRead() {
		report(UUID.randomUUID(), UUID.randomUUID(), null);
		doThrow(new IllegalStateException("Unavailable")).when(accounts).of(any());
		doThrow(new IllegalStateException("Unavailable")).when(reviews).existing(any());

		assertThatNoException().isThrownBy(this::start);

		assertThat(reporters()).hasSize(1);
	}

	@Test
	void erasesOrphansEvenWhenAccountsCannotBeRead() {
		report(UUID.randomUUID(), samples.account(), null);
		doThrow(new IllegalStateException("Unavailable")).when(accounts).of(any());

		start();

		assertThat(count()).isZero();
	}

	private void report(UUID review, UUID reporter, String details) {
		reports.insert(UUID.randomUUID(), review, reporter,
				new NewReport(details == null ? ReportReason.FAKE : ReportReason.OTHER, details), Instant.now());
	}

	private void start() {
		context.publishEvent(new ApplicationReadyEvent(new SpringApplication(), new String[0], context, Duration.ZERO));
	}

	private List<UUID> reporters() {
		return jdbc.sql("SELECT reporter_id FROM report WHERE reporter_id IS NOT NULL").query(UUID.class).list();
	}

	private int count() {
		return jdbc.sql("SELECT count(*) FROM report").query(Integer.class).single();
	}

}
