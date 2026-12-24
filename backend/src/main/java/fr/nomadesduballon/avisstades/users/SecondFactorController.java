package fr.nomadesduballon.avisstades.users;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import fr.nomadesduballon.avisstades.users.SecondFactorCodes.Accepted;
import fr.nomadesduballon.avisstades.users.SecondFactorCodes.IssuedCode;
import fr.nomadesduballon.avisstades.users.SecondFactorCodes.Rejected;
import fr.nomadesduballon.avisstades.users.SecondFactorCodes.Unusable;
import fr.nomadesduballon.avisstades.users.SessionController.SessionView;

/**
 * Confirms the session of a moderator or an administrator with a one-time code sent by e-mail. The code is bound to
 * the session that asked for it; once accepted, the session gets the one-time-token factor, a new identifier and a
 * new CSRF token. Members cannot ask for a code. Codes are never logged.
 */
@RestController
@RequestMapping("/api/session/code")
class SecondFactorController {

	static final String CODE_ATTRIBUTE = "avis-stades.second-factor-code";

	private static final Logger LOGGER = LoggerFactory.getLogger(SecondFactorController.class);

	private final SecondFactorCodes codes;

	private final SignedInSessions signedInSessions;

	private final Clock clock;

	SecondFactorController(SecondFactorCodes codes, SignedInSessions signedInSessions, Clock clock) {
		this.codes = codes;
		this.signedInSessions = signedInSessions;
		this.clock = clock;
	}

	@PostMapping
	ResponseEntity<CodeSent> request(Authentication authentication, HttpServletRequest http) {
		SignedInAccount account = (SignedInAccount) authentication.getPrincipal();
		if (account.role() == AccountRole.MEMBER) {
			LOGGER.warn("Second-factor code not allowed for account {} from {}", account.id(), http.getRemoteAddr());
			throw new SecondFactorNotAllowedException();
		}
		IssuedCode issued = codes.issue(account.id());
		http.getSession().setAttribute(CODE_ATTRIBUTE, issued.id());
		LOGGER.info("Second-factor code sent to account {}", account.id());
		return ResponseEntity.status(HttpStatus.ACCEPTED)
			.body(new CodeSent(maskedEmail(issued.email()), issued.expiresAt()));
	}

	@PostMapping("/verification")
	SessionView verify(@Valid @RequestBody CodeForm form, Authentication authentication, HttpServletRequest http,
			HttpServletResponse response) {
		SignedInAccount account = (SignedInAccount) authentication.getPrincipal();
		HttpSession session = http.getSession();
		if (!(session.getAttribute(CODE_ATTRIBUTE) instanceof UUID codeId)) {
			LOGGER.warn("Second-factor code refused for account {} from {}: no-code", account.id(),
					http.getRemoteAddr());
			throw new CodeExpiredException();
		}
		switch (codes.check(codeId, account.id(), form.code())) {
			case Accepted accepted -> {
				session.removeAttribute(CODE_ATTRIBUTE);
				Authentication confirmed = withSecondFactor(authentication);
				signedInSessions.save(confirmed, http, response);
				LOGGER.info("Second-factor code accepted for account {}", account.id());
				return SessionView.of(confirmed);
			}
			case Rejected rejected -> {
				LOGGER.warn("Second-factor code refused for account {} from {}: wrong", account.id(),
						http.getRemoteAddr());
				throw new InvalidCodeException(rejected.remainingAttempts());
			}
			case Unusable unusable -> {
				LOGGER.warn("Second-factor code refused for account {} from {}: {}", account.id(),
						http.getRemoteAddr(), unusable.reason().name().toLowerCase(Locale.ROOT));
				throw new CodeExpiredException();
			}
		}
	}

	private Authentication withSecondFactor(Authentication authentication) {
		List<GrantedAuthority> authorities = new ArrayList<>(authentication.getAuthorities());
		authorities.add(FactorGrantedAuthority.withAuthority(FactorGrantedAuthority.OTT_AUTHORITY)
			.issuedAt(clock.instant())
			.build());
		UsernamePasswordAuthenticationToken confirmed = UsernamePasswordAuthenticationToken
			.authenticated(authentication.getPrincipal(), null, authorities);
		confirmed.setDetails(authentication.getDetails());
		return confirmed;
	}

	/**
	 * Address shown to the user: its first character, then the domain, as in {@code s•••@exemple.fr}.
	 */
	static String maskedEmail(String email) {
		int at = email.indexOf('@');
		return email.charAt(0) + "•••" + email.substring(at);
	}

	/**
	 * Code typed by the user.
	 *
	 * @param code six digits, without spaces
	 */
	record CodeForm(@NotNull @Pattern(regexp = "\\d{6}") String code) {
	}

	/**
	 * Where the code was sent and until when it is valid.
	 *
	 * @param maskedEmail address the code was sent to, masked
	 * @param expiresAt end of validity of the code
	 */
	record CodeSent(String maskedEmail, Instant expiresAt) {
	}

}
