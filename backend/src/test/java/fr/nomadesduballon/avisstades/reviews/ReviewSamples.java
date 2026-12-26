package fr.nomadesduballon.avisstades.reviews;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Writes reviews straight into the database, on stadiums of the real catalogue. Each one gets an account of its own,
 * because reviews without account are erased.
 */
public class ReviewSamples {

	private final JdbcClient jdbc;

	public ReviewSamples(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * Removes every review, report and decision, the averages computed from them and the accounts created here.
	 */
	public void clear() {
		jdbc.sql("DELETE FROM report").update();
		jdbc.sql("DELETE FROM moderation_decision").update();
		jdbc.sql("DELETE FROM review").update();
		if (jdbc.sql("SELECT to_regclass('stadium_statistics') IS NOT NULL").query(Boolean.class).single()) {
			jdbc.sql("DELETE FROM stadium_statistics").update();
		}
		jdbc.sql("DELETE FROM user_account WHERE email LIKE '%@sample.invalid'").update();
	}

	/**
	 * Creates a verified account that nobody can sign in to.
	 */
	public UUID account() {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO user_account (id, pseudo, email, password_hash, status, terms_version, terms_accepted_at,
				    created_at, verified_at)
				VALUES (:id, :pseudo, :email, '{noop}', 'VERIFIED', '1', now(), now(), now())
				""")
			.param("id", id)
			.param("pseudo", "S" + id.toString().replace("-", "").substring(0, 20))
			.param("email", id + "@sample.invalid")
			.update();
		return id;
	}

	public UUID stadiumId(String slug) {
		return jdbc.sql("SELECT id FROM stadium WHERE slug = :slug").param("slug", slug).query(UUID.class).single();
	}

	public Sample on(String slug) {
		return new Sample(stadiumId(slug));
	}

	public void hide(UUID reviewId) {
		jdbc.sql("UPDATE review SET status = 'HIDDEN' WHERE id = :id").param("id", reviewId).update();
	}

	/**
	 * Review being prepared: published, by an account created for it, without rating nor cost unless said otherwise.
	 */
	public class Sample {

		private final UUID stadium;

		private final Map<Criterion, Integer> ratings = new EnumMap<>(Criterion.class);

		private final Map<CostType, BigDecimal> costs = new EnumMap<>(CostType.class);

		private UUID author;

		private LocalDate visitedOn = LocalDate.of(2026, 11, 9);

		private Instant publishedAt = Instant.parse("2026-11-12T10:00:00Z");

		private String comment;

		private TransportMode transport;

		private String city;

		private String status = "PUBLISHED";

		private Sample(UUID stadium) {
			this.stadium = stadium;
		}

		public Sample by(UUID account) {
			this.author = account;
			return this;
		}

		public Sample visitedOn(LocalDate date) {
			this.visitedOn = date;
			return this;
		}

		public Sample publishedAt(Instant instant) {
			this.publishedAt = instant;
			return this;
		}

		public Sample rated(Criterion criterion, int value) {
			ratings.put(criterion, value);
			return this;
		}

		public Sample spent(CostType type, String amount) {
			costs.put(type, new BigDecimal(amount));
			return this;
		}

		public Sample comment(String text) {
			this.comment = text;
			return this;
		}

		public Sample transport(TransportMode mode) {
			this.transport = mode;
			return this;
		}

		public Sample from(String departureCity) {
			this.city = departureCity;
			return this;
		}

		public Sample hidden() {
			this.status = "HIDDEN";
			return this;
		}

		public UUID save() {
			UUID id = UUID.randomUUID();
			jdbc.sql("""
					INSERT INTO review (id, stadium_id, author_id, visited_on, published_at, status, comment,
					    transport_mode, departure_city)
					VALUES (:id, :stadium, :author, :visitedOn, :publishedAt, :status, :comment, :transport, :city)
					""")
				.param("id", id)
				.param("stadium", stadium)
				.param("author", author == null ? account() : author)
				.param("visitedOn", visitedOn)
				.param("publishedAt", publishedAt.atOffset(ZoneOffset.UTC))
				.param("status", status)
				.param("comment", comment)
				.param("transport", transport == null ? null : transport.name())
				.param("city", city)
				.update();
			ratings.forEach((criterion, value) -> jdbc.sql("INSERT INTO review_rating VALUES (:id, :criterion, :value)")
				.param("id", id)
				.param("criterion", criterion.name())
				.param("value", value)
				.update());
			costs.forEach((type, amount) -> jdbc.sql("INSERT INTO review_cost VALUES (:id, :type, :amount)")
				.param("id", id)
				.param("type", type.name())
				.param("amount", amount)
				.update());
			return id;
		}

	}

}
