package fr.nomadesduballon.avisstades.reviews;

import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reviews of a stadium: anyone reads them, an unknown stadium simply having none, and a signed-in account submits one.
 * The author is always the account of the session, whose identifier is the user name.
 */
@RestController
@RequestMapping("/api/stadiums/{stadiumId}/reviews")
class ReviewController {

	private final PublishedReviews reviews;

	private final ReviewPublishing publishing;

	ReviewController(PublishedReviews reviews, ReviewPublishing publishing) {
		this.reviews = reviews;
		this.publishing = publishing;
	}

	@GetMapping
	ReviewPage list(@PathVariable UUID stadiumId, @RequestParam(defaultValue = "0") @Min(0) @Max(1000) int page) {
		return reviews.page(stadiumId, page);
	}

	@GetMapping("/{reviewId}")
	ReviewPage.Review one(@PathVariable UUID stadiumId, @PathVariable UUID reviewId) {
		return reviews.one(stadiumId, reviewId).orElseThrow(UnknownReviewException::new);
	}

	/**
	 * Publishes a review: 201 when it is saved, 200 with the review already saved when it is sent again.
	 */
	@PostMapping
	ResponseEntity<ReviewPage.Review> submit(@PathVariable UUID stadiumId, @RequestBody ReviewSubmission submission,
			Authentication authentication) {
		ReviewPublishing.Publication publication = publishing.publish(UUID.fromString(authentication.getName()),
				stadiumId, submission);
		return ResponseEntity.status(publication.created() ? HttpStatus.CREATED : HttpStatus.OK)
			.body(publication.review());
	}

}
