package fr.nomadesduballon.avisstades.reviews;

import java.util.UUID;

/**
 * A review has just become visible to everyone.
 *
 * @param reviewId identifier of the review
 * @param stadiumId stadium it is about
 */
public record ReviewPublished(UUID reviewId, UUID stadiumId) {
}
