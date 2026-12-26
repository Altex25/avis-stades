package fr.nomadesduballon.avisstades.moderation;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Turns refused requests of moderators and administrators into problem details that do not echo what was sent. Invalid
 * fields are listed in the {@code errors} property, and the other refusals have a stable {@code code}.
 */
@RestControllerAdvice(assignableTypes = { ModerationController.class, AdminReviewsController.class })
class ModerationErrors {

	@ExceptionHandler({ HandlerMethodValidationException.class, MethodArgumentTypeMismatchException.class,
			HttpMessageNotReadableException.class })
	ProblemDetail invalidRequest() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request");
	}

	@ExceptionHandler
	ProblemDetail invalidDecision(InvalidDecisionException exception) {
		ProblemDetail problem = invalidRequest();
		problem.setProperty("errors", exception.errors());
		return problem;
	}

	@ExceptionHandler(UnknownReportedReviewException.class)
	ProblemDetail unknownReview() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Unknown review");
	}

	@ExceptionHandler(OwnReviewException.class)
	ProblemDetail ownReview() {
		return conflict("Own review", "own-review");
	}

	@ExceptionHandler(OutdatedDecisionException.class)
	ProblemDetail outdated() {
		return conflict("The reports have changed", "outdated");
	}

	private static ProblemDetail conflict(String detail, String code) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, detail);
		problem.setProperty("code", code);
		return problem;
	}

}
