package fr.nomadesduballon.avisstades.reviews;

import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reviews of the signed-in account. The account always comes from the session, and the review of someone else is
 * answered like an unknown one.
 */
@RestController
@RequestMapping("/api/account/reviews")
class MyReviewsController {

	private final MyReviews reviews;

	private final ReviewErasure erasure;

	MyReviewsController(MyReviews reviews, ReviewErasure erasure) {
		this.reviews = reviews;
		this.erasure = erasure;
	}

	@GetMapping
	MyReviewsPage list(@RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int offset,
			Authentication authentication) {
		return reviews.of(account(authentication), offset);
	}

	@GetMapping("/{reviewId}/photos/{photoId}")
	ResponseEntity<Void> photo(@PathVariable UUID reviewId, @PathVariable UUID photoId, Authentication authentication) {
		return ResponseEntity.status(HttpStatus.FOUND)
			.location(reviews.photo(account(authentication), reviewId, photoId).orElseThrow(UnknownReviewException::new))
			.build();
	}

	@DeleteMapping("/{reviewId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable UUID reviewId, Authentication authentication) {
		if (!erasure.eraseOwn(account(authentication), reviewId)) {
			throw new UnknownReviewException();
		}
	}

	private static UUID account(Authentication authentication) {
		return UUID.fromString(authentication.getName());
	}

}
