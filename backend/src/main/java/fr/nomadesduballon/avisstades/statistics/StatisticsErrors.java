package fr.nomadesduballon.avisstades.statistics;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Turns invalid requests on averages into problem details that do not echo what was sent.
 */
@RestControllerAdvice(assignableTypes = StatisticsController.class)
class StatisticsErrors {

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	ProblemDetail invalidRequest() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request");
	}

}
