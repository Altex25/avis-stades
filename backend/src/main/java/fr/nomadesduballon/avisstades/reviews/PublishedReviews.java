package fr.nomadesduballon.avisstades.reviews;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import fr.nomadesduballon.avisstades.users.AccountPseudos;

/**
 * Read access to the published reviews.
 */
@Repository
class PublishedReviews implements ReviewFigures {

	static final int PAGE_SIZE = 10;

	private static final String FIGURES = """
			SELECT r.id, f.criterion, f.cost, f.amount
			FROM review r
			LEFT JOIN LATERAL (
			    SELECT criterion, NULL AS cost, value::numeric AS amount FROM review_rating WHERE review_id = r.id
			    UNION ALL
			    SELECT NULL, type, amount FROM review_cost WHERE review_id = r.id
			) f ON TRUE
			""";

	private final JdbcClient jdbc;

	private final AccountPseudos pseudos;

	PublishedReviews(JdbcClient jdbc, AccountPseudos pseudos) {
		this.jdbc = jdbc;
		this.pseudos = pseudos;
	}

	/**
	 * Reads a page of reviews, from the last published; reviews published at the same instant keep a stable order.
	 */
	ReviewPage page(UUID stadiumId, int page) {
		List<Row> rows = jdbc.sql("""
				SELECT id, author_id, visited_on, published_at, comment, demo
				FROM review
				WHERE stadium_id = :stadium AND status = 'PUBLISHED'
				ORDER BY published_at DESC, id DESC
				LIMIT :limit OFFSET :offset
				""")
			.param("stadium", stadiumId)
			.param("limit", PAGE_SIZE + 1)
			.param("offset", (long) page * PAGE_SIZE)
			.query(PublishedReviews::row)
			.list();
		List<Row> shown = rows.subList(0, Math.min(rows.size(), PAGE_SIZE));
		if (shown.isEmpty()) {
			return new ReviewPage(List.of(), false);
		}
		Map<UUID, Figures> figures = figures(
				jdbc.sql(FIGURES + "WHERE r.id IN (:ids)").param("ids", shown.stream().map(Row::id).toList()));
		Map<UUID, String> authors = pseudos.of(shown.stream().map(Row::author).distinct().toList());
		return new ReviewPage(
				shown.stream().map(row -> review(row, figures.get(row.id()), authors.get(row.author()))).toList(),
				rows.size() > PAGE_SIZE);
	}

	@Override
	public List<Figures> publishedFor(UUID stadiumId) {
		return List.copyOf(figures(jdbc.sql(FIGURES + "WHERE r.stadium_id = :stadium AND r.status = 'PUBLISHED'")
			.param("stadium", stadiumId)).values());
	}

	@Override
	public Set<UUID> reviewedStadiums() {
		return new HashSet<>(jdbc.sql("SELECT DISTINCT stadium_id FROM review WHERE status = 'PUBLISHED'")
			.query(UUID.class)
			.list());
	}

	private static Map<UUID, Figures> figures(JdbcClient.StatementSpec statement) {
		Map<UUID, Figures> figures = new LinkedHashMap<>();
		statement.query((ResultSet line) -> {
			Figures review = figures.computeIfAbsent(line.getObject("id", UUID.class),
					id -> new Figures(new EnumMap<>(Criterion.class), new EnumMap<>(CostType.class)));
			if (line.getString("criterion") != null) {
				review.ratings().put(Criterion.valueOf(line.getString("criterion")), line.getInt("amount"));
			}
			else if (line.getString("cost") != null) {
				review.costs().put(CostType.valueOf(line.getString("cost")), line.getBigDecimal("amount"));
			}
		});
		return figures;
	}

	private static ReviewPage.Review review(Row row, Figures figures, String author) {
		BigDecimal rating = figures.rating();
		return new ReviewPage.Review(row.id(), author, row.visitedOn(), row.publishedAt(),
				rating == null ? null : rating.setScale(1, RoundingMode.HALF_UP),
				figures.ratings()
					.entrySet()
					.stream()
					.map(rated -> new ReviewPage.Rating(rated.getKey(), rated.getValue()))
					.toList(),
				figures.totalCost(), row.comment(), row.demo());
	}

	private static Row row(ResultSet line, int index) throws SQLException {
		return new Row(line.getObject("id", UUID.class), line.getObject("author_id", UUID.class),
				line.getObject("visited_on", LocalDate.class),
				line.getObject("published_at", OffsetDateTime.class).toInstant(), line.getString("comment"),
				line.getBoolean("demo"));
	}

	private record Row(UUID id, UUID author, LocalDate visitedOn, Instant publishedAt, String comment, boolean demo) {
	}

}
