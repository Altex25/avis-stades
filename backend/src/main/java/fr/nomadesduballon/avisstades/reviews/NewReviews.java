package fr.nomadesduballon.avisstades.reviews;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Writes published reviews. The database decides on duplicates, so that two requests at the same time cannot both
 * save a review.
 */
@Repository
class NewReviews {

	private final JdbcClient jdbc;

	NewReviews(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * Saves a review with its ratings and costs, within the transaction of the caller.
	 * @return false, and nothing is saved, when its identifier is taken or when the author has already reviewed this
	 * stadium for the same day
	 */
	boolean insert(UUID author, UUID stadium, Instant publishedAt, NewReview review) {
		int inserted = jdbc.sql("""
				INSERT INTO review (id, stadium_id, author_id, visited_on, published_at, status, comment,
				    transport_mode, departure_city)
				VALUES (:id, :stadium, :author, :visitedOn, :publishedAt, 'PUBLISHED', :comment, :transport, :city)
				ON CONFLICT DO NOTHING
				""")
			.param("id", review.id())
			.param("stadium", stadium)
			.param("author", author)
			.param("visitedOn", review.visitedOn())
			.param("publishedAt", publishedAt.atOffset(ZoneOffset.UTC))
			.param("comment", review.comment())
			.param("transport", review.transport() == null ? null : review.transport().name())
			.param("city", review.departureCity())
			.update();
		if (inserted == 0) {
			return false;
		}
		for (Map.Entry<Criterion, Integer> rating : review.ratings().entrySet()) {
			jdbc.sql("INSERT INTO review_rating (review_id, criterion, value) VALUES (:id, :criterion, :value)")
				.param("id", review.id())
				.param("criterion", rating.getKey().name())
				.param("value", rating.getValue())
				.update();
		}
		for (Map.Entry<CostType, BigDecimal> cost : review.costs().entrySet()) {
			jdbc.sql("INSERT INTO review_cost (review_id, type, amount) VALUES (:id, :type, :amount)")
				.param("id", review.id())
				.param("type", cost.getKey().name())
				.param("amount", cost.getValue())
				.update();
		}
		return true;
	}

	/**
	 * Author of a review, published or hidden.
	 */
	Optional<UUID> authorOf(UUID reviewId) {
		return jdbc.sql("SELECT author_id FROM review WHERE id = :id").param("id", reviewId).query(UUID.class).optional();
	}

}
