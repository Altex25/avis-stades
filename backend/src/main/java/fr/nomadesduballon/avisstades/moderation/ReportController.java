package fr.nomadesduballon.avisstades.moderation;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lets a signed-in account report a review. The reporter is always the account of the session, whose identifier is
 * the user name, and is never told to anyone.
 */
@RestController
class ReportController {

	private final ReviewReporting reporting;

	ReportController(ReviewReporting reporting) {
		this.reporting = reporting;
	}

	@PostMapping("/api/reviews/{reviewId}/reports")
	@ResponseStatus(HttpStatus.CREATED)
	void report(@PathVariable UUID reviewId, @RequestBody ReportSubmission submission, Authentication authentication) {
		reporting.report(UUID.fromString(authentication.getName()), reviewId, submission);
	}

}
