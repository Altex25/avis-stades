package fr.nomadesduballon.avisstades.reviews;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What the other modules may ask about a review.
 */
public interface ReviewDirectory {

	/**
	 * Finds a review that everyone can read; a hidden, erased or unknown review is absent.
	 */
	Optional<PublishedReview> published(UUID reviewId);

	/**
	 * Finds a review like {@link #published}, and keeps it published until the transaction of the caller ends.
	 */
	Optional<PublishedReview> holdPublished(UUID reviewId);

	/**
	 * Those of these reviews that still exist, hidden ones included.
	 */
	Set<UUID> existing(Collection<UUID> reviewIds);

	/**
	 * Published review, without its content.
	 *
	 * @param id identifier of the review
	 * @param stadiumId stadium it is about
	 * @param authorId account that wrote it; never to be made public
	 */
	record PublishedReview(UUID id, UUID stadiumId, UUID authorId) {
	}

}
