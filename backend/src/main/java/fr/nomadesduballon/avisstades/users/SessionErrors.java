package fr.nomadesduballon.avisstades.users;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns sign-in errors into problem details. Wrong credentials get one generic answer whatever the field at fault,
 * and the unverified state is only told once the password has been proved.
 */
@RestControllerAdvice(assignableTypes = SessionController.class)
class SessionErrors {

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ProblemDetail invalidRequest() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request");
	}

	@ExceptionHandler(BadCredentialsException.class)
	ProblemDetail badCredentials() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Invalid e-mail address or password");
	}

	@ExceptionHandler(SignInThrottledException.class)
	ResponseEntity<ProblemDetail> throttled(SignInThrottledException exception) {
		return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
			.header(HttpHeaders.RETRY_AFTER, Long.toString(exception.retryAfterSeconds()))
			.body(ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
					"Too many sign-in attempts, try again later"));
	}

	@ExceptionHandler(DisabledException.class)
	ProblemDetail unverified() {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN,
				"Confirm the e-mail address of the account first");
		problem.setProperty("code", "email-not-verified");
		return problem;
	}

}
