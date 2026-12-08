package fr.nomadesduballon.avisstades.users;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

/**
 * Stores a newly proved authentication in the HTTP session, as Spring Security documents for storing it manually:
 * a new session identifier, a new CSRF token sent with the response, then the security context saved in the session.
 */
@Component
class SignedInSessions {

	private final SessionAuthenticationStrategy changeSessionId = new ChangeSessionIdAuthenticationStrategy();

	private final SessionAuthenticationStrategy renewCsrfToken;

	private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();

	private final SecurityContextHolderStrategy securityContextHolder = SecurityContextHolder
		.getContextHolderStrategy();

	SignedInSessions(CsrfTokenRepository csrfTokenRepository) {
		this.renewCsrfToken = new CsrfAuthenticationStrategy(csrfTokenRepository);
	}

	void save(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
		changeSessionId.onAuthentication(authentication, request, response);
		renewCsrfToken.onAuthentication(authentication, request, response);
		((CsrfToken) request.getAttribute(CsrfToken.class.getName())).getToken();
		SecurityContext context = securityContextHolder.createEmptyContext();
		context.setAuthentication(authentication);
		securityContextHolder.setContext(context);
		securityContextRepository.saveContext(context, request, response);
	}

	/**
	 * Whether the session has been confirmed with a one-time code.
	 */
	static boolean hasSecondFactor(Authentication authentication) {
		return authentication != null && authentication.getAuthorities()
			.stream()
			.anyMatch(authority -> FactorGrantedAuthority.OTT_AUTHORITY.equals(authority.getAuthority()));
	}

}
