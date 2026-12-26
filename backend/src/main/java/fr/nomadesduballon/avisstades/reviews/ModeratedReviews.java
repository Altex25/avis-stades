package fr.nomadesduballon.avisstades.reviews;

import java.net.URI;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Hides, restores, erases and reads reviews for the moderation. Each change is announced once, so that the averages
 * follow.
 */
@Repository
class ModeratedReviews implements ReviewModeration {

	private final JdbcClient jdbc;

	private final PublishedReviews reviews;

	private final ReviewPhotos photos;

	private final ReviewErasure erasure;

	private final ApplicationEventPublisher events;

	ModeratedReviews(JdbcClient jdbc, PublishedReviews reviews, ReviewPhotos photos, ReviewErasure erasure,
			ApplicationEventPublisher events) {
		this.jdbc = jdbc;
		this.reviews = reviews;
		this.photos = photos;
		this.erasure = erasure;
		this.events = events;
	}

	@Override
	public List<ModeratedReview> find(Collection<UUID> reviewIds) {
		Map<UUID, ReviewPage.Review> contents = reviews.findAll(reviewIds)
			.stream()
			.collect(Collectors.toMap(ReviewPage.Review::id, Function.identity()));
		if (contents.isEmpty()) {
			return List.of();
		}
		return jdbc.sql("SELECT id, stadium_id, author_id, status FROM review WHERE id IN (:ids)")
			.param("ids", contents.keySet())
			.query((line, index) -> new ModeratedReview(contents.get(line.getObject("id", UUID.class)),
					line.getObject("stadium_id", UUID.class), line.getObject("author_id", UUID.class),
					"HIDDEN".equals(line.getString("status"))))
			.list();
	}

	@Override
	public Optional<URI> photo(UUID reviewId, UUID photoId) {
		return photos.full(reviewId, photoId);
	}

	@Override
	public void lock(UUID reviewId) {
		jdbc.sql("SELECT id FROM review WHERE id = :id FOR UPDATE").param("id", reviewId).query(UUID.class).optional();
	}

	@Override
	public boolean hide(UUID reviewId) {
		return change(reviewId, "PUBLISHED", "HIDDEN", ReviewHidden::new);
	}

	@Override
	public boolean restore(UUID reviewId) {
		return change(reviewId, "HIDDEN", "PUBLISHED", ReviewPublished::new);
	}

	@Override
	public void erase(UUID reviewId) {
		erasure.erase(List.of(reviewId));
	}

	private boolean change(UUID reviewId, String from, String to, BiFunction<UUID, UUID, Object> event) {
		return jdbc.sql("UPDATE review SET status = :to WHERE id = :id AND status = :from RETURNING stadium_id")
			.param("id", reviewId)
			.param("from", from)
			.param("to", to)
			.query(UUID.class)
			.optional()
			.map(stadium -> {
				events.publishEvent(event.apply(reviewId, stadium));
				return true;
			})
			.orElse(false);
	}

}
