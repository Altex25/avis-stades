package fr.nomadesduballon.avisstades.reviews;

import java.net.URI;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import fr.nomadesduballon.avisstades.reviews.HidingReasons.Hiding;
import fr.nomadesduballon.avisstades.reviews.MyReviewsPage.MyReview;
import fr.nomadesduballon.avisstades.stadiums.StadiumDirectory;
import fr.nomadesduballon.avisstades.stadiums.StadiumDirectory.StadiumLabel;

/**
 * Read access of an account to its own reviews, published or hidden.
 */
@Repository
class MyReviews {

	private static final int PAGE_SIZE = 20;

	private final JdbcClient jdbc;

	private final PublishedReviews reviews;

	private final NewReviews newReviews;

	private final ReviewPhotos photos;

	private final HidingReasons reasons;

	private final StadiumDirectory stadiums;

	MyReviews(JdbcClient jdbc, PublishedReviews reviews, NewReviews newReviews, ReviewPhotos photos,
			HidingReasons reasons, StadiumDirectory stadiums) {
		this.jdbc = jdbc;
		this.reviews = reviews;
		this.newReviews = newReviews;
		this.photos = photos;
		this.reasons = reasons;
		this.stadiums = stadiums;
	}

	/**
	 * Reads the reviews of an account from the last published.
	 * @param offset how many reviews are already shown; a page number would skip one after a deletion
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	MyReviewsPage of(UUID author, int offset) {
		int total = jdbc.sql("SELECT count(*) FROM review WHERE author_id = :author")
			.param("author", author)
			.query(Integer.class)
			.single();
		List<Row> rows = jdbc.sql("""
				SELECT id, stadium_id, status, departure_city FROM review WHERE author_id = :author
				ORDER BY published_at DESC, id DESC LIMIT :limit OFFSET :offset
				""")
			.param("author", author)
			.param("limit", PAGE_SIZE)
			.param("offset", offset)
			.query(MyReviews::row)
			.list();
		Map<UUID, ReviewPage.Review> contents = reviews.findAll(rows.stream().map(Row::id).toList())
			.stream()
			.collect(Collectors.toMap(ReviewPage.Review::id, Function.identity()));
		Map<UUID, StadiumLabel> labels = stadiums.labels(rows.stream().map(Row::stadium).distinct().toList());
		Map<UUID, Hiding> hidings = reasons.of(rows.stream().filter(Row::hidden).map(Row::id).toList());
		return new MyReviewsPage(total, (long) offset + rows.size() < total,
				rows.stream()
					.map(row -> new MyReview(contents.get(row.id()), labels.get(row.stadium()), row.departureCity(),
							row.hidden(), hidings.get(row.id())))
					.toList());
	}

	/**
	 * Address of a whole photo of a review, if this account wrote it.
	 */
	Optional<URI> photo(UUID author, UUID reviewId, UUID photoId) {
		return newReviews.authorOf(reviewId).filter(author::equals).flatMap(own -> photos.full(reviewId, photoId));
	}

	private static Row row(ResultSet line, int index) throws SQLException {
		return new Row(line.getObject("id", UUID.class), line.getObject("stadium_id", UUID.class),
				"HIDDEN".equals(line.getString("status")), line.getString("departure_city"));
	}

	private record Row(UUID id, UUID stadium, boolean hidden, String departureCity) {
	}

}
