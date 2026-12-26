package fr.nomadesduballon.avisstades.stadiums;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import fr.nomadesduballon.avisstades.photos.PhotosUnavailableException;

/**
 * Turns refused requests of the administrators on stadiums into problem details that do not echo what was sent. Invalid
 * fields are listed in the {@code errors} property with a stable code.
 */
@RestControllerAdvice(assignableTypes = AdminStadiumsController.class)
class AdminStadiumErrors {

	@ExceptionHandler({ HandlerMethodValidationException.class, HttpMessageNotReadableException.class,
			MissingServletRequestPartException.class, MultipartException.class })
	ProblemDetail invalidRequest() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request");
	}

	@ExceptionHandler
	ProblemDetail invalidPhoto(InvalidStadiumPhotoException exception) {
		ProblemDetail problem = invalidRequest();
		problem.setProperty("errors", exception.errors());
		return problem;
	}

	@ExceptionHandler(StadiumNotFoundException.class)
	ProblemDetail notFound() {
		return problem(HttpStatus.NOT_FOUND, "Unknown stadium", "stadium-not-found");
	}

	@ExceptionHandler({ PhotosUnavailableException.class, StadiumPhotoBusyException.class })
	ProblemDetail photosUnavailable() {
		return problem(HttpStatus.SERVICE_UNAVAILABLE, "Photos cannot be stored for now", "photos-unavailable");
	}

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	ProblemDetail tooLarge() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE, "Request too large");
	}

	private static ProblemDetail problem(HttpStatus status, String detail, String code) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setProperty("code", code);
		return problem;
	}

}
