package fr.nomadesduballon.avisstades.reviews;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import fr.nomadesduballon.avisstades.users.AccountPseudos;

/**
 * Read access to the published reviews.
 */
@Repository
class PublishedReviews implements ReviewFigures, ReviewDirectory {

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

	private final ReviewPhotos photos;

	PublishedReviews(JdbcClient jdbc, AccountPseudos pseudos, ReviewPhotos photos) {
		this.jdbc = jdbc;
		this.pseudos = pseudos;
		this.photos = photos;
	}

	/**
	 * Reads a page of reviews, from the last published; reviews published at the same instant keep a stable order.
	 * Reviews and their figures come from the same instant, even if a review is erased meanwhile.
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	ReviewPage page(UUID stadiumId, int page) {
		List<Row> rows = jdbc.sql("""
				SELECT * FROM review
				WHERE stadium_id = :stadium AND status = 'PUBLISHED'
				ORDER BY published_at DESC, id DESC
				LIMIT :limit OFFSET :offset
				""")
			.param("stadium", stadiumId)
			.param("limit", PAGE_SIZE + 1)
			.param("offset", (long) page * PAGE_SIZE)
			.query(PublishedReviews::row)
			.list();
		return new ReviewPage(complete(rows.subList(0, Math.min(rows.size(), PAGE_SIZE))), rows.size() > PAGE_SIZE);
	}

	/**
	 * Reads one published review of a stadium, as the list shows it.
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	Optional<ReviewPage.Review> one(UUID stadiumId, UUID reviewId) {
		return published(reviewId).filter(review -> review.stadiumId().equals(stadiumId)).map(review -> find(reviewId));
	}

	/**
	 * Address of a whole photo of a published review of a stadium.
	 */
	Optional<URI> photo(UUID stadiumId, UUID reviewId, UUID photoId) {
		return published(reviewId).filter(review -> review.stadiumId().equals(stadiumId))
			.flatMap(review -> photos.full(reviewId, photoId));
	}

	@Override
	public Optional<PublishedReview> published(UUID reviewId) {
		return published(reviewId, "");
	}

	@Override
	public Optional<PublishedReview> holdPublished(UUID reviewId) {
		return published(reviewId, "FOR SHARE");
	}

	private Optional<PublishedReview> published(UUID reviewId, String lock) {
		return jdbc
			.sql("SELECT id, stadium_id, author_id FROM review WHERE id = :id AND status = 'PUBLISHED' " + lock)
			.param("id", reviewId)
			.query((line, index) -> new PublishedReview(line.getObject("id", UUID.class),
					line.getObject("stadium_id", UUID.class), line.getObject("author_id", UUID.class)))
			.optional();
	}

	@Override
	public Set<UUID> existing(Collection<UUID> reviewIds) {
		if (reviewIds.isEmpty()) {
			return Set.of();
		}
		return new HashSet<>(
				jdbc.sql("SELECT id FROM review WHERE id IN (:ids)").param("ids", reviewIds).query(UUID.class).list());
	}

	/**
	 * Reads one review as the list shows it, whatever its status, within the transaction of the caller.
	 */
	ReviewPage.Review find(UUID reviewId) {
		return findAll(List.of(reviewId)).getFirst();
	}

	/**
	 * Reads reviews as the list shows them, whatever their status; those that no longer exist are absent.
	 */
	List<ReviewPage.Review> findAll(Collection<UUID> reviewIds) {
		if (reviewIds.isEmpty()) {
			return List.of();
		}
		return complete(jdbc.sql("SELECT * FROM review WHERE id IN (:ids)")
			.param("ids", reviewIds)
			.query(PublishedReviews::row)
			.list());
	}

	private List<ReviewPage.Review> complete(List<Row> rows) {
		if (rows.isEmpty()) {
			return List.of();
		}
		Map<UUID, String> authors = pseudos.of(rows.stream().map(Row::author).distinct().toList());
		List<UUID> ids = rows.stream().map(Row::id).toList();
		Map<UUID, Figures> figures = figures(jdbc.sql(FIGURES + "WHERE r.id IN (:ids)").param("ids", ids));
		Map<UUID, List<ReviewPage.Photo>> shown = photos.of(ids);
		return rows.stream()
			.map(row -> review(row, figures.get(row.id()), authors.get(row.author()),
					shown.getOrDefault(row.id(), List.of())))
			.toList();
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

	private static ReviewPage.Review review(Row row, Figures figures, String author,
			List<ReviewPage.Photo> photos) {
		BigDecimal rating = figures.rating();
		return new ReviewPage.Review(row.id(), author, row.visitedOn(), row.publishedAt(),
				rating == null ? null : rating.setScale(1, RoundingMode.HALF_UP),
				figures.ratings()
					.entrySet()
					.stream()
					.map(rated -> new ReviewPage.Rating(rated.getKey(), rated.getValue()))
					.toList(),
				figures.totalCost(), row.transport(), row.comment(), row.demo(), photos);
	}

	private static Row row(ResultSet line, int index) throws SQLException {
		String transport = line.getString("transport_mode");
		return new Row(line.getObject("id", UUID.class), line.getObject("author_id", UUID.class),
				line.getObject("visited_on", LocalDate.class),
				line.getObject("published_at", OffsetDateTime.class).toInstant(),
				transport == null ? null : TransportMode.valueOf(transport), line.getString("comment"),
				line.getBoolean("demo"));
	}

	private record Row(UUID id, UUID author, LocalDate visitedOn, Instant publishedAt, TransportMode transport,
			String comment, boolean demo) {
	}

}
