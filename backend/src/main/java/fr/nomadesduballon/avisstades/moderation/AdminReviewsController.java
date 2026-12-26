package fr.nomadesduballon.avisstades.moderation;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import fr.nomadesduballon.avisstades.moderation.ModerationViews.AdminReview;

/**
 * Deletion of reviews by administrators, whose sessions the security rules have confirmed with a one-time code.
 */
@RestController
@RequestMapping("/api/admin/reviews/{reviewId}")
class AdminReviewsController {

	private final ReviewRemoval removal;

	AdminReviewsController(ReviewRemoval removal) {
		this.removal = removal;
	}

	@GetMapping
	AdminReview review(@PathVariable UUID reviewId, Authentication authentication) {
		return removal.read(account(authentication), reviewId);
	}

	@GetMapping("/photos/{photoId}")
	ResponseEntity<Void> photo(@PathVariable UUID reviewId, @PathVariable UUID photoId) {
		return ResponseEntity.status(HttpStatus.FOUND).location(removal.photo(reviewId, photoId)).build();
	}

	@PostMapping("/deletion")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable UUID reviewId, @RequestBody RemovalSubmission submission, Authentication authentication) {
		removal.remove(account(authentication), reviewId, submission);
	}

	private static UUID account(Authentication authentication) {
		return UUID.fromString(authentication.getName());
	}

}
