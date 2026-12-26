package fr.nomadesduballon.avisstades.moderation;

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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import fr.nomadesduballon.avisstades.moderation.ModerationViews.Journal;
import fr.nomadesduballon.avisstades.moderation.ModerationViews.Queue;
import fr.nomadesduballon.avisstades.moderation.ModerationViews.ReviewFile;

/**
 * Handling of reports by moderators, whose sessions the security rules have confirmed with a one-time code. The
 * moderator is always the account of the session, whose identifier is the user name.
 */
@RestController
@RequestMapping("/api/moderation")
class ModerationController {

	private final ReportReading reading;

	private final ReportHandling handling;

	ModerationController(ReportReading reading, ReportHandling handling) {
		this.reading = reading;
		this.handling = handling;
	}

	@GetMapping("/queue")
	Queue queue(@RequestParam(defaultValue = "0") @Min(0) @Max(1000) int page) {
		return reading.queue(page);
	}

	@GetMapping("/reviews/{reviewId}")
	ReviewFile review(@PathVariable UUID reviewId, Authentication authentication) {
		return reading.file(reviewId, account(authentication));
	}

	/**
	 * Leads to a whole photo of a reported review, hidden or not, for a few minutes.
	 */
	@GetMapping("/reviews/{reviewId}/photos/{photoId}")
	ResponseEntity<Void> photo(@PathVariable UUID reviewId, @PathVariable UUID photoId) {
		return ResponseEntity.status(HttpStatus.FOUND).location(reading.photo(reviewId, photoId)).build();
	}

	@PostMapping("/reviews/{reviewId}/decisions")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void decide(@PathVariable UUID reviewId, @RequestBody DecisionSubmission submission,
			Authentication authentication) {
		handling.decide(account(authentication), reviewId, submission);
	}

	@GetMapping("/decisions")
	Journal decisions(@RequestParam(defaultValue = "0") @Min(0) @Max(1000) int page) {
		return reading.journal(page);
	}

	private static UUID account(Authentication authentication) {
		return UUID.fromString(authentication.getName());
	}

}
