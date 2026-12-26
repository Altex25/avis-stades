package fr.nomadesduballon.avisstades.reviews;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Part of the published reviews of a stadium, from the newest.
 *
 * @param reviews reviews of this page
 * @param hasMore whether an older review exists
 */
public record ReviewPage(List<Review> reviews, boolean hasMore) {

	/**
	 * Review as anyone can read it. It never tells who the author is beyond the pseudo.
	 *
	 * @param id identifier of the review
	 * @param author pseudo of the author, or null when the account no longer exists
	 * @param visitedOn day of the visit
	 * @param publishedAt date of publication
	 * @param rating average of the rated criteria, to one decimal, or null when none is rated
	 * @param ratings rated criteria, in display order
	 * @param totalCost sum of the expense items in euros, or null when none is filled in
	 * @param transport main means of transport, or null when it is not given
	 * @param comment plain text, or null
	 * @param demo whether the review is fictitious
	 * @param photos three photos at most, in the order of the author
	 */
	public record Review(UUID id, String author, LocalDate visitedOn, Instant publishedAt, BigDecimal rating,
			List<Rating> ratings, BigDecimal totalCost, TransportMode transport, String comment, boolean demo,
			List<Photo> photos) {
	}

	/**
	 * Photo of a review.
	 *
	 * @param id identifier of the photo
	 * @param description what it shows, or null when it is decorative
	 * @param width width in pixels of the whole photo
	 * @param height height in pixels of the whole photo
	 * @param thumbnail address of the small version, valid for an hour, or null when the storage is not set up
	 */
	public record Photo(UUID id, String description, int width, int height, URI thumbnail) {
	}

	/**
	 * Value from 1 to 5 given to a criterion.
	 */
	public record Rating(Criterion criterion, int value) {
	}

}
