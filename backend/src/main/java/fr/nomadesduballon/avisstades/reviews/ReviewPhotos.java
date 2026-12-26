package fr.nomadesduballon.avisstades.reviews;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import fr.nomadesduballon.avisstades.photos.PhotoStore;
import fr.nomadesduballon.avisstades.photos.PhotoStore.StoredPhoto;
import fr.nomadesduballon.avisstades.photos.PhotoUsage;
import fr.nomadesduballon.avisstades.reviews.NewReview.Caption;

/**
 * Photos of the reviews: which ones, in what order, and what they show. The files are kept by the photos module.
 */
@Repository
class ReviewPhotos implements PhotoUsage {

	private final JdbcClient jdbc;

	private final PhotoStore store;

	ReviewPhotos(JdbcClient jdbc, PhotoStore store) {
		this.jdbc = jdbc;
		this.store = store;
	}

	/**
	 * Attaches stored photos to a review, with their captions in the same order, within the transaction of the caller.
	 */
	void insert(UUID reviewId, List<StoredPhoto> photos, List<Caption> captions) {
		for (int position = 0; position < photos.size(); position++) {
			StoredPhoto photo = photos.get(position);
			jdbc.sql("""
					INSERT INTO review_photo (photo_key, review_id, position, description, width, height)
					VALUES (:key, :review, :position, :description, :width, :height)
					""")
				.param("key", photo.key())
				.param("review", reviewId)
				.param("position", position)
				.param("description", captions.get(position).description())
				.param("width", photo.width())
				.param("height", photo.height())
				.update();
		}
	}

	/**
	 * Photos of these reviews, in order, each with an address that shows its thumbnail for an hour.
	 */
	Map<UUID, List<ReviewPage.Photo>> of(Collection<UUID> reviewIds) {
		Map<UUID, List<ReviewPage.Photo>> photos = new HashMap<>();
		jdbc.sql("SELECT * FROM review_photo WHERE review_id IN (:ids) ORDER BY review_id, position")
			.param("ids", reviewIds)
			.query(line -> {
				UUID key = line.getObject("photo_key", UUID.class);
				photos.computeIfAbsent(line.getObject("review_id", UUID.class), id -> new ArrayList<>())
					.add(new ReviewPage.Photo(key, line.getString("description"), line.getInt("width"),
							line.getInt("height"), store.thumbnail(key).orElse(null)));
			});
		return photos;
	}

	/**
	 * Address that shows a whole photo for a few minutes, if it belongs to this review.
	 */
	Optional<URI> full(UUID reviewId, UUID photoId) {
		return jdbc.sql("SELECT photo_key FROM review_photo WHERE review_id = :review AND photo_key = :photo")
			.param("review", reviewId)
			.param("photo", photoId)
			.query(UUID.class)
			.optional()
			.flatMap(store::full);
	}

	/**
	 * Erases the files of every photo of an author, once the transaction of the caller is committed.
	 */
	void discardThoseOf(UUID author) {
		store.discard(jdbc.sql("""
				SELECT p.photo_key FROM review_photo p JOIN review r ON r.id = p.review_id WHERE r.author_id = :author
				""").param("author", author).query(UUID.class).list());
	}

	@Override
	public Set<UUID> used(Collection<UUID> keys) {
		if (keys.isEmpty()) {
			return Set.of();
		}
		return new HashSet<>(jdbc.sql("SELECT photo_key FROM review_photo WHERE photo_key IN (:keys)")
			.param("keys", keys)
			.query(UUID.class)
			.list());
	}

}
