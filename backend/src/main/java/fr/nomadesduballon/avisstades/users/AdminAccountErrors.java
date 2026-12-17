package fr.nomadesduballon.avisstades.users;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

/**
 * Turns administration errors into problem details. Keeping the last administrator is logged as a warning.
 */
@RestControllerAdvice(assignableTypes = AdminAccountsController.class)
class AdminAccountErrors {

	private static final Logger LOGGER = LoggerFactory.getLogger(AdminAccountsController.class);

	@ExceptionHandler({ MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
			HandlerMethodValidationException.class, MissingServletRequestParameterException.class })
	ProblemDetail invalidRequest() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request");
	}

	@ExceptionHandler(LastAdminException.class)
	ProblemDetail lastAdmin(LastAdminException exception, HttpServletRequest http) {
		LOGGER.warn("Last administrator kept for account {}, asked by {} from {}", exception.accountId(),
				http.getUserPrincipal().getName(), http.getRemoteAddr());
		return problem(HttpStatus.CONFLICT, "Appoint another administrator first", "last-admin");
	}

	@ExceptionHandler(AccountNotVerifiedException.class)
	ProblemDetail notVerified() {
		return problem(HttpStatus.CONFLICT, "The account has not confirmed its e-mail address", "account-not-verified");
	}

	@ExceptionHandler(AccountNotFoundException.class)
	ProblemDetail notFound() {
		return problem(HttpStatus.NOT_FOUND, "Unknown account", "account-not-found");
	}

	private static ProblemDetail problem(HttpStatus status, String detail, String code) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setProperty("code", code);
		return problem;
	}

}
