package fr.nomadesduballon.avisstades.reviews;

import java.net.URI;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What the moderation may do with a review. Whoever calls it has checked the rights of the user.
 */
public interface ReviewModeration {

	/**
	 * Reads reviews whatever their status; those that no longer exist are absent. The departure city is left out.
	 */
	List<ModeratedReview> find(Collection<UUID> reviewIds);

	/**
	 * Address that shows a whole photo of a review for a few minutes, whatever the status of the review.
	 */
	Optional<URI> photo(UUID reviewId, UUID photoId);

	/**
	 * Keeps anyone else from changing, erasing or reporting this review until the transaction of the caller ends.
	 */
	void lock(UUID reviewId);

	/**
	 * Hides a published review from everyone and from the averages, within the transaction of the caller.
	 * @return false, and nothing changes, when the review is not published
	 */
	boolean hide(UUID reviewId);

	/**
	 * Publishes a hidden review again, within the transaction of the caller.
	 * @return false, and nothing changes, when the review is not hidden
	 */
	boolean restore(UUID reviewId);

	/**
	 * Erases a review for good with its photos, whatever its status, within the transaction of the caller.
	 */
	void erase(UUID reviewId);

	/**
	 * Review as a moderator reads it.
	 *
	 * @param content the review as everyone reads it when it is published
	 * @param stadiumId stadium it is about
	 * @param authorId account that wrote it; never to be made public
	 * @param hidden whether the moderation has hidden it
	 */
	record ModeratedReview(ReviewPage.Review content, UUID stadiumId, UUID authorId, boolean hidden) {
	}

}
