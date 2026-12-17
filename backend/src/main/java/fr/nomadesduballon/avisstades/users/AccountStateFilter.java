package fr.nomadesduballon.avisstades.users;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Makes the database the reference for the role of a signed-in account. On every API request of a signed-in
 * session, it reads the account again: a deleted or unverified account loses its session and goes on as a visitor;
 * otherwise the session gets the role stored in the database, keeps its password factor, and keeps its one-time-code
 * factor only if the code was confirmed after the last change of role. The session is saved again only when
 * something changed. A failure to read the account fails the request rather than trusting the session.
 */
class AccountStateFilter extends OncePerRequestFilter {

	private static final RequestMatcher API = PathPatternRequestMatcher.withDefaults().matcher("/api/**");

	private final AccountRepository accounts;

	private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();

	private final SecurityContextHolderStrategy securityContextHolder = SecurityContextHolder
		.getContextHolderStrategy();

	AccountStateFilter(AccountRepository accounts) {
		this.accounts = accounts;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !API.matches(request);
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Authentication authentication = securityContextHolder.getContext().getAuthentication();
		if (authentication != null && authentication.getPrincipal() instanceof SignedInAccount signedIn) {
			Optional<Account> account = accounts.findById(signedIn.id()).filter(Account::isVerified);
			if (account.isEmpty()) {
				HttpSession session = request.getSession(false);
				if (session != null) {
					session.invalidate();
				}
				securityContextHolder.clearContext();
			}
			else {
				Authentication current = current(authentication, signedIn, account.get());
				if (current != authentication) {
					SecurityContext context = securityContextHolder.createEmptyContext();
					context.setAuthentication(current);
					securityContextHolder.setContext(context);
					securityContextRepository.saveContext(context, request, response);
				}
			}
		}
		chain.doFilter(request, response);
	}

	private static Authentication current(Authentication authentication, SignedInAccount signedIn, Account account) {
		SignedInAccount principal = SignedInAccount.from(account);
		List<GrantedAuthority> authorities = new ArrayList<>(principal.getAuthorities());
		for (GrantedAuthority authority : authentication.getAuthorities()) {
			String name = authority.getAuthority();
			if (!name.startsWith("ROLE_") && (!FactorGrantedAuthority.OTT_AUTHORITY.equals(name)
					|| confirmedAfter(authority, account.getRoleChangedAt()))) {
				authorities.add(authority);
			}
		}
		if (principal.role() == signedIn.role() && principal.pseudo().equals(signedIn.pseudo())
				&& names(authorities).equals(names(authentication.getAuthorities()))) {
			return authentication;
		}
		UsernamePasswordAuthenticationToken updated = UsernamePasswordAuthenticationToken.authenticated(principal,
				null, authorities);
		updated.setDetails(authentication.getDetails());
		return updated;
	}

	private static boolean confirmedAfter(GrantedAuthority code, Instant roleChangedAt) {
		return roleChangedAt == null
				|| (code instanceof FactorGrantedAuthority factor && factor.getIssuedAt().isAfter(roleChangedAt));
	}

	private static Set<String> names(Iterable<? extends GrantedAuthority> authorities) {
		Set<String> names = new HashSet<>();
		authorities.forEach(authority -> names.add(authority.getAuthority()));
		return names;
	}

}
