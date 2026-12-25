package fr.nomadesduballon.avisstades.moderation;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Turns refused reports into problem details that do not echo what was sent. Invalid fields are listed in the
 * {@code errors} property, and the other refusals have a stable {@code code}.
 */
@RestControllerAdvice(assignableTypes = ReportController.class)
class ReportErrors {

	@ExceptionHandler({ MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class })
	ProblemDetail invalidRequest() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request");
	}

	@ExceptionHandler
	ProblemDetail invalidReport(InvalidReportException exception) {
		ProblemDetail problem = invalidRequest();
		problem.setProperty("errors", exception.errors());
		return problem;
	}

	@ExceptionHandler(ReviewNotPublishedException.class)
	ProblemDetail reviewNotPublished() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Unknown review");
	}

	@ExceptionHandler(OwnReviewException.class)
	ProblemDetail ownReview() {
		return conflict("Own review", "own-review");
	}

	@ExceptionHandler(AlreadyReportedException.class)
	ProblemDetail alreadyReported() {
		return conflict("Review already reported", "already-reported");
	}

	@ExceptionHandler(TooManyReportsException.class)
	ResponseEntity<ProblemDetail> tooManyReports() {
		return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
			.header(HttpHeaders.RETRY_AFTER, "3600")
			.body(ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, "Too many reports, try again later"));
	}

	private static ProblemDetail conflict(String detail, String code) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, detail);
		problem.setProperty("code", code);
		return problem;
	}

}
