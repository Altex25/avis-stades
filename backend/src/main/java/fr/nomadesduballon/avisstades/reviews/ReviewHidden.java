package fr.nomadesduballon.avisstades.reviews;

import java.util.UUID;

/**
 * A published review has been hidden by the moderation.
 *
 * @param reviewId identifier of the review
 * @param stadiumId stadium it is about
 */
public record ReviewHidden(UUID reviewId, UUID stadiumId) {
}
