package fr.nomadesduballon.avisstades.moderation;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import fr.nomadesduballon.avisstades.reviews.ReviewModeration.ModeratedReview;

/**
 * Journal of the moderation. A decision is never changed: another one is taken.
 */
@Repository
class Decisions {

	private final JdbcClient jdbc;

	Decisions(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * Writes a decision, within the transaction of the caller. The statement of a deletion is left out, as it is from
	 * the earlier decisions about a review that no longer exists.
	 */
	void insert(UUID id, ModeratedReview review, UUID moderator, NewDecision decision, Instant decidedAt) {
		boolean erased = decision.outcome() == DecisionOutcome.DELETED;
		jdbc.sql("""
				INSERT INTO moderation_decision (id, review_id, stadium_id, moderator_id, outcome, ground, statement,
				    erased, decided_at)
				VALUES (:id, :review, :stadium, :moderator, :outcome, :ground, :statement, :erased, :decidedAt)
				""")
			.param("id", id)
			.param("review", review.content().id())
			.param("stadium", review.stadiumId())
			.param("moderator", moderator)
			.param("outcome", decision.outcome().name())
			.param("ground", decision.ground() == null ? null : decision.ground().name())
			.param("statement", erased ? null : decision.statement())
			.param("erased", erased)
			.param("decidedAt", decidedAt.atOffset(ZoneOffset.UTC))
			.update();
	}

	Optional<StoredDecision> find(UUID id) {
		return jdbc.sql("SELECT * FROM moderation_decision WHERE id = :id")
			.param("id", id)
			.query(Decisions::decision)
			.optional();
	}

	/**
	 * Accounts that took at least one decision, those already forgotten left out.
	 */
	List<UUID> moderators() {
		return jdbc.sql("SELECT DISTINCT moderator_id FROM moderation_decision WHERE moderator_id IS NOT NULL")
			.query(UUID.class)
			.list();
	}

	/**
	 * Reviews with at least one decision, those already known as erased left out.
	 */
	List<UUID> reviews() {
		return jdbc.sql("SELECT DISTINCT review_id FROM moderation_decision WHERE NOT erased").query(UUID.class).list();
	}

	/**
	 * Keeps the decisions of an account without any link to it.
	 */
	void forgetModerator(UUID account) {
		jdbc.sql("UPDATE moderation_decision SET moderator_id = NULL WHERE moderator_id = :account")
			.param("account", account)
			.update();
	}

	/**
	 * Keeps the decisions about an erased review without their statements, which are about its author.
	 */
	void eraseStatementsAbout(UUID review) {
		jdbc.sql("UPDATE moderation_decision SET statement = NULL, erased = TRUE WHERE review_id = :review")
			.param("review", review)
			.update();
	}

	List<StoredDecision> latest(int limit, long offset) {
		return jdbc.sql("SELECT * FROM moderation_decision ORDER BY decided_at DESC, id DESC LIMIT :limit OFFSET :offset")
			.param("limit", limit)
			.param("offset", offset)
			.query(Decisions::decision)
			.list();
	}

	List<StoredDecision> about(UUID review) {
		return jdbc.sql("SELECT * FROM moderation_decision WHERE review_id = :review ORDER BY decided_at DESC, id DESC")
			.param("review", review)
			.query(Decisions::decision)
			.list();
	}

	/**
	 * Identifies the latest decision about a review.
	 */
	Optional<UUID> lastAbout(UUID review) {
		return jdbc.sql("""
				SELECT id FROM moderation_decision WHERE review_id = :review ORDER BY decided_at DESC, id DESC LIMIT 1
				""").param("review", review).query(UUID.class).optional();
	}

	/**
	 * Last decision about each of these reviews; those never decided are absent.
	 */
	List<StoredDecision> lastAbout(Collection<UUID> reviews) {
		if (reviews.isEmpty()) {
			return List.of();
		}
		return jdbc.sql("""
				SELECT DISTINCT ON (review_id) * FROM moderation_decision WHERE review_id IN (:reviews)
				ORDER BY review_id, decided_at DESC, id DESC
				""").param("reviews", reviews).query(Decisions::decision).list();
	}

	private static StoredDecision decision(ResultSet line, int index) throws SQLException {
		String ground = line.getString("ground");
		return new StoredDecision(line.getObject("id", UUID.class), line.getObject("review_id", UUID.class),
				line.getObject("stadium_id", UUID.class), line.getObject("moderator_id", UUID.class),
				DecisionOutcome.valueOf(line.getString("outcome")), ground == null ? null : ReportReason.valueOf(ground),
				line.getString("statement"), line.getBoolean("erased"),
				line.getObject("decided_at", OffsetDateTime.class).toInstant());
	}

	/**
	 * Decision as it is stored; the moderator is null once their account is deleted.
	 */
	record StoredDecision(UUID id, UUID reviewId, UUID stadiumId, UUID moderatorId, DecisionOutcome outcome,
			ReportReason ground, String statement, boolean erased, Instant decidedAt) {
	}

}
