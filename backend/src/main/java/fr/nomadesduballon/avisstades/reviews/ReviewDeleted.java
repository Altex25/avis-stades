package fr.nomadesduballon.avisstades.reviews;

import java.util.UUID;

/**
 * A review no longer exists, because its author or an administrator deleted it, or because the account of its
 * author was deleted.
 *
 * @param reviewId identifier of the review
 * @param stadiumId stadium it was about
 */
public record ReviewDeleted(UUID reviewId, UUID stadiumId) {
}
