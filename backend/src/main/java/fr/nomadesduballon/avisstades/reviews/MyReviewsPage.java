package fr.nomadesduballon.avisstades.reviews;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

import fr.nomadesduballon.avisstades.reviews.HidingReasons.Hiding;
import fr.nomadesduballon.avisstades.stadiums.StadiumDirectory.StadiumLabel;

/**
 * Part of the reviews of an account, for this account only.
 *
 * @param total how many reviews the account has
 * @param hasMore whether older reviews follow
 */
record MyReviewsPage(int total, boolean hasMore, List<MyReview> reviews) {

	/**
	 * Review as its author sees it.
	 *
	 * @param content the review as everyone reads it
	 * @param departureCity city that nobody else sees
	 * @param hiding why the review is hidden, if it is and if the moderation said so
	 */
	record MyReview(@JsonUnwrapped ReviewPage.Review content, StadiumLabel stadium, String departureCity, boolean hidden,
			Hiding hiding) {
	}

}
