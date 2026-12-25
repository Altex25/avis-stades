package fr.nomadesduballon.avisstades.moderation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.moderation.ModerationQueue.Waiting;
import fr.nomadesduballon.avisstades.reviews.ReviewSamples;

/**
 * What the moderation tells the module that sends e-mails.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class DecisionNoticesTests {

	private static final String LENS = "stade-bollaert-delelis";

	private static final Instant NOW = Instant.parse("2026-12-26T07:00:00Z");

	@Autowired
	JdbcClient jdbc;

	@Autowired
	Reports reports;

	@Autowired
	ReportHandling handling;

	@Autowired
	DecisionNotices notices;

	@Autowired
	ModerationQueue queue;

	ReviewSamples samples;

	@BeforeEach
	@AfterEach
	void removeReviews() {
		samples = new ReviewSamples(jdbc);
		samples.clear();
	}

	@Test
	void describesADecision() {
		UUID author = samples.account();
		UUID review = samples.on(LENS).by(author).visitedOn(LocalDate.of(2026, 11, 9)).save();
		UUID reporter = report(review, NOW);
		reports.forgetReporter(report(review, NOW));

		handling.decide(samples.account(), review,
				new DecisionSubmission(DecisionOutcome.HIDDEN, ReportReason.FAKE, "Faux", 2, null));

		assertThat(notices.of(decision())).hasValueSatisfying(notice -> {
			assertThat(notice.authorId()).isEqualTo(author);
			assertThat(notice.stadiumId()).isEqualTo(samples.stadiumId(LENS));
			assertThat(notice.visitedOn()).isEqualTo(LocalDate.of(2026, 11, 9));
			assertThat(notice.outcome()).isEqualTo(DecisionOutcome.HIDDEN);
			assertThat(notice.ground()).isEqualTo(ReportReason.FAKE);
			assertThat(notice.statement()).isEqualTo("Faux");
			assertThat(notice.reporters()).containsExactly(reporter);
			assertThat(notice.toString()).doesNotContain("Faux");
		});
		jdbc.sql("DELETE FROM review").update();
		assertThat(notices.of(decision())).isEmpty();
		assertThat(notices.of(UUID.randomUUID())).isEmpty();
	}

	@Test
	void countsWhatWaits() {
		Instant yesterday = NOW.minusSeconds(24 * 3600);
		assertThat(queue.waiting(yesterday)).isEqualTo(new Waiting(0, 0));
		UUID old = samples.on(LENS).save();
		report(old, yesterday.minusSeconds(1));
		report(old, NOW);
		report(samples.on(LENS).save(), yesterday.plusSeconds(1));

		assertThat(queue.waiting(yesterday)).isEqualTo(new Waiting(2, 1));
	}

	private UUID report(UUID review, Instant reportedAt) {
		UUID reporter = samples.account();
		reports.insert(UUID.randomUUID(), review, reporter, new NewReport(ReportReason.FAKE, null), reportedAt);
		return reporter;
	}

	private UUID decision() {
		return jdbc.sql("SELECT id FROM moderation_decision").query(UUID.class).single();
	}

}
