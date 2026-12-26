package fr.nomadesduballon.avisstades.reviews;

import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import fr.nomadesduballon.avisstades.photos.PhotosUnavailableException;
import fr.nomadesduballon.avisstades.reviews.InvalidReviewException.FieldError;

/**
 * Turns refused requests on reviews into problem details that do not echo what was sent. Invalid fields are listed in
 * the {@code errors} property with a stable code, so that the PWA can attach a message to each field.
 */
@RestControllerAdvice(assignableTypes = { ReviewController.class, MyReviewsController.class })
class ReviewErrors {

	@ExceptionHandler({ HandlerMethodValidationException.class, MethodArgumentTypeMismatchException.class,
			HttpMessageNotReadableException.class, MissingServletRequestPartException.class, MultipartException.class })
	ProblemDetail invalidRequest() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request");
	}

	@ExceptionHandler
	ProblemDetail invalidReview(InvalidReviewException exception) {
		return withErrors(invalidRequest(), exception.errors());
	}

	@ExceptionHandler(VisitAlreadyReviewedException.class)
	ProblemDetail visitAlreadyReviewed() {
		return withErrors(ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Visit already reviewed"),
				List.of(new FieldError("visitedOn", "already-reviewed")));
	}

	@ExceptionHandler(ReviewIdentifierConflictException.class)
	ProblemDetail identifierConflict() {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Identifier already used");
		problem.setProperty("code", "id-conflict");
		return problem;
	}

	@ExceptionHandler({ PhotosUnavailableException.class, TooManyUploadsException.class })
	ProblemDetail photosUnavailable() {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
				"Photos cannot be stored for now");
		problem.setProperty("code", "photos-unavailable");
		return problem;
	}

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	ProblemDetail tooLarge() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE, "Request too large");
	}

	@ExceptionHandler(UnknownStadiumException.class)
	ProblemDetail unknownStadium() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Unknown stadium");
	}

	@ExceptionHandler(UnknownReviewException.class)
	ProblemDetail unknownReview() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Unknown review");
	}

	@ExceptionHandler(TooManyReviewsException.class)
	ResponseEntity<ProblemDetail> tooManyReviews() {
		return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
			.header(HttpHeaders.RETRY_AFTER, "3600")
			.body(ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, "Too many reviews, try again later"));
	}

	private static ProblemDetail withErrors(ProblemDetail problem, List<FieldError> errors) {
		problem.setProperty("errors", errors);
		return problem;
	}

}
