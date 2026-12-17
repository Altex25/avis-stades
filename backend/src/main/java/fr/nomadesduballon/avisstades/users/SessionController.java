package fr.nomadesduballon.avisstades.users;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sign-in and current session. Attempts are slowed down after repeated failures ({@link LoginThrottle}) and logged
 * with a fingerprint of the address, never the address or the password. A successful sign-in is stored by
 * {@link SignedInSessions}; sign-out is handled by Spring Security.
 */
@RestController
@RequestMapping("/api/session")
class SessionController {

	private static final Logger LOGGER = LoggerFactory.getLogger(SessionController.class);

	private static final int FINGERPRINT_LENGTH = 12;

	private final AuthenticationManager authenticationManager;

	private final LoginThrottle throttle;

	private final SignedInSessions signedInSessions;

	SessionController(AuthenticationManager authenticationManager, SignedInSessions signedInSessions, Clock clock) {
		this.authenticationManager = authenticationManager;
		this.signedInSessions = signedInSessions;
		this.throttle = new LoginThrottle(clock);
	}

	@PostMapping
	SessionView signIn(@Valid @RequestBody SignInRequest request, HttpServletRequest http,
			HttpServletResponse response) {
		String addressKey = addressKey(request.email());
		String fingerprint = addressKey.substring(0, FINGERPRINT_LENGTH);
		String remoteAddress = http.getRemoteAddr();
		String client = LoginThrottle.clientKey(remoteAddress);
		Optional<Duration> wait = throttle.begin(addressKey, client);
		if (wait.isPresent()) {
			long seconds = (wait.get().toMillis() + 999) / 1000;
			LOGGER.warn("Sign-in throttled for address {} from {}, retry in {}s", fingerprint, remoteAddress, seconds);
			throw new SignInThrottledException(seconds);
		}
		Authentication authentication;
		try {
			authentication = authenticationManager.authenticate(
					UsernamePasswordAuthenticationToken.unauthenticated(request.email(), request.password()));
		}
		catch (BadCredentialsException exception) {
			LOGGER.warn("Sign-in failed for address {} from {}", fingerprint, remoteAddress);
			throw exception;
		}
		catch (DisabledException exception) {
			throttle.recordSuccess(addressKey, client);
			LOGGER.info("Sign-in refused for unverified address {} from {}", fingerprint, remoteAddress);
			throw exception;
		}
		throttle.recordSuccess(addressKey, client);
		SignedInAccount account = (SignedInAccount) authentication.getPrincipal();
		LOGGER.info("Sign-in succeeded for account {}", account.id());
		signedInSessions.save(authentication, http, response);
		return SessionView.of(authentication);
	}

	@GetMapping
	ResponseEntity<SessionView> current(Authentication authentication) {
		if (authentication == null || !(authentication.getPrincipal() instanceof SignedInAccount)) {
			return ResponseEntity.noContent().build();
		}
		return ResponseEntity.ok(SessionView.of(authentication));
	}

	/**
	 * Hexadecimal SHA-256 of the normalized address: the throttling key, whose first characters identify the
	 * address in the logs without revealing it.
	 */
	static String addressKey(String email) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256")
				.digest(Account.normalizeEmail(email).getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException(exception);
		}
	}

	/**
	 * Sign-in form.
	 *
	 * @param email e-mail address of the account, whatever its case
	 * @param password password of the account
	 */
	record SignInRequest(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 128) String password) {
	}

	/**
	 * Signed-in user, as shown by the PWA.
	 *
	 * @param pseudo public name of the account
	 * @param role role of the account, as stored in the database at this request
	 * @param secondFactor whether the session has been confirmed with a one-time code
	 */
	record SessionView(String pseudo, AccountRole role, boolean secondFactor) {

		static SessionView of(Authentication authentication) {
			SignedInAccount account = (SignedInAccount) authentication.getPrincipal();
			return new SessionView(account.pseudo(), account.role(), SignedInSessions.hasSecondFactor(authentication));
		}

	}

}
