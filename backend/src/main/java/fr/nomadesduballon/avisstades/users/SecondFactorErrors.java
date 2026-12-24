package fr.nomadesduballon.avisstades.users;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns one-time code errors into problem details. A malformed code is refused without counting an attempt.
 */
@RestControllerAdvice(assignableTypes = SecondFactorController.class)
class SecondFactorErrors {

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ProblemDetail invalidRequest() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request");
	}

	@ExceptionHandler(SecondFactorNotAllowedException.class)
	ProblemDetail notAllowed() {
		return problem(HttpStatus.FORBIDDEN, "Only moderators and administrators confirm their session with a code",
				"second-factor-not-allowed");
	}

	@ExceptionHandler(InvalidCodeException.class)
	ProblemDetail invalidCode(InvalidCodeException exception) {
		ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, "Wrong code", "invalid-code");
		problem.setProperty("remainingAttempts", exception.remainingAttempts());
		return problem;
	}

	@ExceptionHandler(CodeExpiredException.class)
	ProblemDetail codeExpired() {
		return problem(HttpStatus.BAD_REQUEST, "The code has expired or is no longer valid, ask for a new one",
				"code-expired");
	}

	@ExceptionHandler(CodeRequestThrottledException.class)
	ResponseEntity<ProblemDetail> throttled(CodeRequestThrottledException exception) {
		return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
			.header(HttpHeaders.RETRY_AFTER, Long.toString(exception.retryAfterSeconds()))
			.body(ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
					"Too many code requests, try again later"));
	}

	private static ProblemDetail problem(HttpStatus status, String detail, String code) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setProperty("code", code);
		return problem;
	}

}
