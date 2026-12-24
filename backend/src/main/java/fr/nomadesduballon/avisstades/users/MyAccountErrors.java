package fr.nomadesduballon.avisstades.users;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns errors on the account of the signed-in user into problem details. An account deleted meanwhile is answered
 * as a session that has ended.
 */
@RestControllerAdvice(assignableTypes = MyAccountController.class)
class MyAccountErrors {

	@ExceptionHandler({ MethodArgumentNotValidException.class, HttpMessageNotReadableException.class })
	ProblemDetail invalidRequest() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request");
	}

	@ExceptionHandler(WrongPasswordException.class)
	ProblemDetail wrongPassword() {
		return problem(HttpStatus.BAD_REQUEST, "Wrong password", "wrong-password");
	}

	@ExceptionHandler(SignInThrottledException.class)
	ResponseEntity<ProblemDetail> throttled(SignInThrottledException exception) {
		return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
			.header(HttpHeaders.RETRY_AFTER, Long.toString(exception.retryAfterSeconds()))
			.body(ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
					"Too many password attempts, try again later"));
	}

	@ExceptionHandler(LastAdminException.class)
	ProblemDetail lastAdmin() {
		return problem(HttpStatus.CONFLICT, "Appoint another administrator first", "last-admin");
	}

	@ExceptionHandler(AccountNotFoundException.class)
	ProblemDetail deleted() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "The session has ended");
	}

	private static ProblemDetail problem(HttpStatus status, String detail, String code) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setProperty("code", code);
		return problem;
	}

}
