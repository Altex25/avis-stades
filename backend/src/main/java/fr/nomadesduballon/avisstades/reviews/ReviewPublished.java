package fr.nomadesduballon.avisstades.reviews;

import java.util.UUID;

/**
 * A review has just become visible to everyone, because its author publishes it or the moderation restores it.
 *
 * @param reviewId identifier of the review
 * @param stadiumId stadium it is about
 */
public record ReviewPublished(UUID reviewId, UUID stadiumId) {
}
