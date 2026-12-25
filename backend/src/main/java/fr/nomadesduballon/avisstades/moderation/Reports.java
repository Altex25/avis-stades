package fr.nomadesduballon.avisstades.moderation;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Stored reports. The database decides on duplicates, so that two requests at the same time cannot both save one.
 */
@Repository
class Reports {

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

}
