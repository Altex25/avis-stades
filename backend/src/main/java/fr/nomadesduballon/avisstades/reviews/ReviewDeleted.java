package fr.nomadesduballon.avisstades.reviews;

import java.util.UUID;

/**
 * A review no longer exists, because its author deleted it or their account.
 *
 * @param reviewId identifier of the review
 * @param stadiumId stadium it was about
 */
public record ReviewDeleted(UUID reviewId, UUID stadiumId) {
}
