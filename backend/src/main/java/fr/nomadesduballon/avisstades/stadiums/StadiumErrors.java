package fr.nomadesduballon.avisstades.stadiums;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

/**
 * Turns catalogue errors into problem details.
 */
@RestControllerAdvice(assignableTypes = StadiumController.class)
class StadiumErrors {

	@ExceptionHandler(HandlerMethodValidationException.class)
	ProblemDetail invalidRequest() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request");
	}

	@ExceptionHandler(StadiumNotFoundException.class)
	ProblemDetail notFound() {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Unknown stadium");
		problem.setProperty("code", "stadium-not-found");
		return problem;
	}

}
