package fr.nomadesduballon.avisstades.users;

import java.util.List;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns registration errors into problem details whose {@code errors} property lists the invalid fields with a
 * stable code, so that the PWA can attach a message to each field.
 */
@RestControllerAdvice(assignableTypes = AccountController.class)
class AccountErrors {

	private static final Map<String, String> CODES = Map.of("NotBlank", "required", "AssertTrue", "required", "Email",
			"invalid", "Pattern", "invalid", "Size", "invalid");

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ProblemDetail invalidRequest(MethodArgumentNotValidException exception) {
		List<FieldError> errors = exception.getBindingResult()
			.getFieldErrors()
			.stream()
			.map(error -> new FieldError(error.getField(), CODES.getOrDefault(error.getCode(), "invalid")))
			.distinct()
			.toList();
		return withErrors(HttpStatus.BAD_REQUEST, "Invalid request", errors);
	}

	@ExceptionHandler(WeakPasswordException.class)
	ProblemDetail weakPassword(WeakPasswordException exception) {
		return withErrors(HttpStatus.BAD_REQUEST, "Invalid request",
				List.of(new FieldError("password", exception.code())));
	}

	@ExceptionHandler(WrongPasswordException.class)
	ProblemDetail wrongPassword() {
		return withErrors(HttpStatus.BAD_REQUEST, "Wrong password", List.of(new FieldError("password", "wrong")));
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ProblemDetail> concurrentRegistration(DataIntegrityViolationException exception) {
		String message = String.valueOf(exception.getMostSpecificCause().getMessage());
		if (message.contains("user_account_pseudo_key")) {
			return ResponseEntity.status(HttpStatus.CONFLICT).body(pseudoTaken());
		}
		return ResponseEntity.status(HttpStatus.ACCEPTED).build();
	}

	@ExceptionHandler(PseudoAlreadyTakenException.class)
	ProblemDetail pseudoTaken() {
		return withErrors(HttpStatus.CONFLICT, "Pseudo already taken", List.of(new FieldError("pseudo", "taken")));
	}

	@ExceptionHandler(InvalidVerificationLinkException.class)
	ProblemDetail invalidLink() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.GONE, "The verification link is invalid or has expired");
	}

	@ExceptionHandler(TooManyRequestsException.class)
	ProblemDetail tooManyRequests() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, "Too many requests, try again later");
	}

	private static ProblemDetail withErrors(HttpStatus status, String detail, List<FieldError> errors) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setProperty("errors", errors);
		return problem;
	}

	/**
	 * Invalid field of a request.
	 *
	 * @param field name of the field
	 * @param code reason: {@code required}, {@code invalid}, {@code weak}, {@code too-long},
	 * {@code wrong} or {@code taken}
	 */
	record FieldError(String field, String code) {
	}

}
