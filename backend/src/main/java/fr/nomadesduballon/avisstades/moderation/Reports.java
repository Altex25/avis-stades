package fr.nomadesduballon.avisstades.moderation;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import fr.nomadesduballon.avisstades.moderation.ModerationViews.ReasonCount;
import fr.nomadesduballon.avisstades.moderation.ModerationViews.ReasonDetails;

/**
 * Stored reports. The database decides on duplicates, so that two requests at the same time cannot both save one.
 */
@Repository
class Reports implements ModerationQueue {

	private final JdbcClient jdbc;

	Reports(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * Saves a report to be handled, within the transaction of the caller.
	 * @return false, and nothing is saved, when this account has already reported this review
	 */
	boolean insert(UUID id, UUID review, UUID reporter, NewReport report, Instant reportedAt) {
		return jdbc.sql("""
				INSERT INTO report (id, review_id, reporter_id, reason, details, status, created_at)
				VALUES (:id, :review, :reporter, :reason, :details, 'PENDING', :createdAt)
				ON CONFLICT DO NOTHING
				""")
			.param("id", id)
			.param("review", review)
			.param("reporter", reporter)
			.param("reason", report.reason().name())
			.param("details", report.details())
			.param("createdAt", reportedAt.atOffset(ZoneOffset.UTC))
			.update() == 1;
	}

	/**
	 * Closes the open reports of a review with a decision, within the transaction of the caller.
	 * @return how many reports were open
	 */
	int close(UUID review, UUID decision) {
		return jdbc
			.sql("UPDATE report SET status = 'HANDLED', decision_id = :decision WHERE review_id = :review AND status = 'PENDING'")
			.param("review", review)
			.param("decision", decision)
			.update();
	}

	/**
	 * Reviews that have open reports, from the oldest first report.
	 */
	List<OpenCase> open(int limit, long offset) {
		return jdbc.sql("""
				SELECT review_id, min(created_at) AS first_reported_at FROM report WHERE status = 'PENDING'
				GROUP BY review_id ORDER BY first_reported_at, review_id LIMIT :limit OFFSET :offset
				""")
			.param("limit", limit)
			.param("offset", offset)
			.query((line, index) -> new OpenCase(line.getObject("review_id", UUID.class),
					line.getObject("first_reported_at", OffsetDateTime.class).toInstant()))
			.list();
	}

	@Override
	public Waiting waiting(Instant before) {
		return jdbc.sql("""
				SELECT count(*) AS reviews, count(*) FILTER (WHERE first_reported_at < :before) AS older
				FROM (SELECT min(created_at) AS first_reported_at FROM report WHERE status = 'PENDING' GROUP BY review_id)
				    AS waiting
				""")
			.param("before", before.atOffset(ZoneOffset.UTC))
			.query((line, index) -> new Waiting(line.getInt("reviews"), line.getInt("older")))
			.single();
	}

	/**
	 * Accounts whose reports a decision closed, deleted ones left out.
	 */
	List<UUID> reportersOf(UUID decision) {
		return jdbc.sql("""
				SELECT reporter_id FROM report WHERE decision_id = :decision AND reporter_id IS NOT NULL
				ORDER BY created_at, id
				""").param("decision", decision).query(UUID.class).list();
	}

	/**
	 * Members whose report about this review still waits for a decision, from the oldest; deleted accounts are left out.
	 */
	List<UUID> openReportersOf(UUID review) {
		return jdbc.sql("""
				SELECT reporter_id FROM report WHERE review_id = :review AND status = 'PENDING' AND reporter_id IS NOT NULL
				ORDER BY created_at, id
				""").param("review", review).query(UUID.class).list();
	}

	int openCount() {
		return jdbc.sql("SELECT count(DISTINCT review_id) FROM report WHERE status = 'PENDING'")
			.query(Integer.class)
			.single();
	}

	/**
	 * Reasons of the open reports of these reviews, from the most frequent.
	 */
	Map<UUID, List<ReasonCount>> openReasons(Collection<UUID> reviews) {
		Map<UUID, List<ReasonCount>> reasons = new HashMap<>();
		for (UUID review : reviews) {
			reasons.put(review,
					openDetails(review).stream().map(reason -> new ReasonCount(reason.reason(), reason.count())).toList());
		}
		return reasons;
	}

	/**
	 * Open reports of a review by reason, from the most frequent, with what the members wrote.
	 */
	List<ReasonDetails> openDetails(UUID review) {
		Map<ReportReason, List<Optional<String>>> written = new EnumMap<>(ReportReason.class);
		jdbc.sql("SELECT reason, details FROM report WHERE review_id = :review AND status = 'PENDING' ORDER BY created_at, id")
			.param("review", review)
			.query(line -> {
				written.computeIfAbsent(ReportReason.valueOf(line.getString("reason")), reason -> new ArrayList<>())
					.add(Optional.ofNullable(line.getString("details")));
			});
		return written.entrySet()
			.stream()
			.map(reason -> new ReasonDetails(reason.getKey(), reason.getValue().size(),
					reason.getValue().stream().flatMap(Optional::stream).toList()))
			.sorted(Comparator.comparingInt(ReasonDetails::count).reversed())
			.toList();
	}

	/**
	 * Accounts that sent at least one report, those already forgotten left out.
	 */
	List<UUID> reporters() {
		return jdbc.sql("SELECT DISTINCT reporter_id FROM report WHERE reporter_id IS NOT NULL").query(UUID.class).list();
	}

	/**
	 * Reviews that have at least one report.
	 */
	List<UUID> reviews() {
		return jdbc.sql("SELECT DISTINCT review_id FROM report").query(UUID.class).list();
	}

	/**
	 * Keeps the reports of an account without any link to it.
	 */
	void forgetReporter(UUID account) {
		jdbc.sql("UPDATE report SET reporter_id = NULL WHERE reporter_id = :account").param("account", account).update();
	}

	void eraseAbout(UUID review) {
		jdbc.sql("DELETE FROM report WHERE review_id = :review").param("review", review).update();
	}

	/**
	 * Review waiting for a decision.
	 */
	record OpenCase(UUID reviewId, Instant firstReportedAt) {
	}

}
