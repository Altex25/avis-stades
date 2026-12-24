package fr.nomadesduballon.avisstades.users;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.csrf.CsrfLogoutHandler;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The account of the signed-in user: what it holds, and its deletion. A deletion is confirmed by the password, whose
 * attempts share the slowdown of sign-in ({@link LoginThrottle}); once done, the session of the request ends as on
 * sign-out, and the other sessions of the account end at their next request. Logs give the account identifier and
 * the client address only.
 */
@RestController
@RequestMapping("/api/account")
class MyAccountController {

	private static final Logger LOGGER = LoggerFactory.getLogger(MyAccountController.class);

	private final AccountRepository accounts;

	private final AccountDeletion accountDeletion;

	private final PasswordEncoder passwordEncoder;

	private final LoginThrottle throttle;

	private final CsrfTokenRepository csrfTokenRepository;

	MyAccountController(AccountRepository accounts, AccountDeletion accountDeletion, PasswordEncoder passwordEncoder,
			LoginThrottle throttle, CsrfTokenRepository csrfTokenRepository) {
		this.accounts = accounts;
		this.accountDeletion = accountDeletion;
		this.passwordEncoder = passwordEncoder;
		this.throttle = throttle;
		this.csrfTokenRepository = csrfTokenRepository;
	}

	@GetMapping
	MyAccountView describe(Authentication authentication) {
		Account account = accounts.findById(signedIn(authentication).id()).orElseThrow(AccountNotFoundException::new);
		return new MyAccountView(account.getPseudo(), account.getEmail(), account.getRole(), account.getCreatedAt());
	}

	@PostMapping("/deletion")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@Valid @RequestBody DeletionRequest request, Authentication authentication, HttpServletRequest http,
			HttpServletResponse response) {
		SignedInAccount signedIn = signedIn(authentication);
		Account account = accounts.findById(signedIn.id()).orElseThrow(AccountNotFoundException::new);
		String remoteAddress = http.getRemoteAddr();
		String addressKey = SessionController.addressKey(account.getEmail());
		String client = LoginThrottle.clientKey(remoteAddress);
		Optional<Duration> wait = throttle.begin(addressKey, client);
		if (wait.isPresent()) {
			refused(signedIn, remoteAddress, "throttled");
			throw new SignInThrottledException((wait.get().toMillis() + 999) / 1000);
		}
		if (!passwordEncoder.matches(request.password(), account.getPasswordHash())) {
			refused(signedIn, remoteAddress, "wrong-password");
			throw new WrongPasswordException();
		}
		throttle.recordSuccess(addressKey, client);
		try {
			accountDeletion.delete(signedIn.id());
		}
		catch (LastAdminException exception) {
			refused(signedIn, remoteAddress, "last-admin");
			throw exception;
		}
		LOGGER.info("Account {} deleted from {}", signedIn.id(), remoteAddress);
		new CookieClearingLogoutHandler("JSESSIONID").logout(http, response, authentication);
		new CsrfLogoutHandler(csrfTokenRepository).logout(http, response, authentication);
		new SecurityContextLogoutHandler().logout(http, response, authentication);
	}

	private static void refused(SignedInAccount signedIn, String remoteAddress, String reason) {
		LOGGER.warn("Account deletion refused for account {} from {}: {}", signedIn.id(), remoteAddress, reason);
	}

	private static SignedInAccount signedIn(Authentication authentication) {
		return (SignedInAccount) authentication.getPrincipal();
	}

	/**
	 * Confirmation of a deletion.
	 *
	 * @param password current password of the account, compared as typed
	 */
	record DeletionRequest(@NotBlank @Size(max = 128) String password) {
	}

	/**
	 * The account, as shown to its holder.
	 *
	 * @param pseudo public name of the account
	 * @param email address of the account
	 * @param role role of the account
	 * @param registeredAt date of the registration
	 */
	record MyAccountView(String pseudo, String email, AccountRole role, Instant registeredAt) {
	}

}
