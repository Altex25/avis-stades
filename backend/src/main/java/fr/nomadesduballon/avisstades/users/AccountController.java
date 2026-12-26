package fr.nomadesduballon.avisstades.users;

import java.time.Clock;
import java.time.Duration;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import fr.nomadesduballon.avisstades.RequestRateLimiter;

/**
 * Registration and e-mail verification endpoints.
 */
@RestController
@RequestMapping("/api/accounts")
class AccountController {

	static final int REQUESTS_PER_CLIENT_PER_HOUR = 10;

	private final AccountRegistration registration;

	private final RequestRateLimiter registrationLimiter;

	private final RequestRateLimiter verificationLinkLimiter;

	AccountController(AccountRegistration registration, Clock clock) {
		this.registration = registration;
		this.registrationLimiter = new RequestRateLimiter(clock, Duration.ofHours(1), REQUESTS_PER_CLIENT_PER_HOUR);
		this.verificationLinkLimiter = new RequestRateLimiter(clock, Duration.ofHours(1), REQUESTS_PER_CLIENT_PER_HOUR);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.ACCEPTED)
	void register(@Valid @RequestBody RegistrationRequest request, HttpServletRequest http) {
		if (!registrationLimiter.tryAcquire(http.getRemoteAddr())) {
			throw new TooManyRequestsException();
		}
		registration.register(request.pseudo(), request.email(), request.password());
	}

	@PostMapping("/verifications")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void verify(@Valid @RequestBody VerificationRequest request) {
		registration.verify(request.token(), request.password());
	}

	@PostMapping("/verification-links")
	@ResponseStatus(HttpStatus.ACCEPTED)
	void resendVerificationLink(@Valid @RequestBody VerificationLinkRequest request, HttpServletRequest http) {
		if (!verificationLinkLimiter.tryAcquire(http.getRemoteAddr())) {
			throw new TooManyRequestsException();
		}
		registration.resendVerificationEmail(request.email());
	}

	/**
	 * Registration form.
	 *
	 * @param pseudo public name, 3 to 30 letters, digits, dots, hyphens or underscores
	 * @param email e-mail address to verify
	 * @param password password following {@link PasswordPolicy}
	 * @param termsAccepted whether the terms of use are accepted
	 */
	record RegistrationRequest(@NotBlank @Pattern(regexp = "[\\p{L}\\p{N}._-]{3,30}") String pseudo,
			@NotBlank @Email @Size(max = 254) String email,
			@NotBlank @Size(max = 128) String password, @AssertTrue boolean termsAccepted) {
	}

	/**
	 * Confirmation of an address.
	 *
	 * @param token token received in the verification link
	 * @param password password chosen at registration
	 */
	record VerificationRequest(@NotBlank @Size(max = 64) String token, @NotBlank @Size(max = 128) String password) {
	}

	/**
	 * Request for a new verification link.
	 *
	 * @param email address of the account
	 */
	record VerificationLinkRequest(@NotBlank @Email @Size(max = 254) String email) {
	}

}
