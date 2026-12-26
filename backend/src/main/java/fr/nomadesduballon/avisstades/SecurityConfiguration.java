package fr.nomadesduballon.avisstades;

import jakarta.servlet.Filter;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authorization.AuthorizationManagerFactories;
import org.springframework.security.authorization.DefaultAuthorizationManagerFactory;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.DelegatingMissingAuthorityAccessDeniedHandler;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.savedrequest.NullRequestCache;

/**
 * HTTP security of the single deployable: the health probe, the read-only catalogue with its reviews and averages,
 * the registration and sign-in endpoints are public, the PWA is served on {@code GET}, and every other request is
 * denied. Moderation and administration routes require the role and, natively, both the password and the one-time
 * code factors; a missing code is answered with a problem detail that the PWA recognises, and members are refused
 * without being asked for a code. Before any rule is applied, the users module brings the session up to date with
 * the stored account, so that a change of role counts from the next request. The CSRF token is kept in a cookie
 * readable by the PWA, and renewed on sign-in. A signed-in user submits and reports reviews, and reads and deletes their own
 * account. Signing out invalidates the session, deletes its cookie and answers without content. A test environment
 * asks search engines not to index it.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

	@Bean
	CsrfTokenRepository csrfTokenRepository() {
		return CookieCsrfTokenRepository.withHttpOnlyFalse();
	}

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, CsrfTokenRepository csrfTokenRepository,
			LogoutHandler signOutLog, @Qualifier("accountStateFilter") Filter accountStateFilter,
			@Value("${app.environment.no-index:false}") boolean noIndex) {
		DefaultAuthorizationManagerFactory<RequestAuthorizationContext> moderators = secondFactorFor("ROLE_MODERATOR");
		DefaultAuthorizationManagerFactory<RequestAuthorizationContext> admins = secondFactorFor("ROLE_ADMIN");
		DelegatingMissingAuthorityAccessDeniedHandler missingSecondFactor = DelegatingMissingAuthorityAccessDeniedHandler
			.builder()
			.addEntryPointFor(new SecondFactorRequiredEntryPoint(), FactorGrantedAuthority.OTT_AUTHORITY)
			.build();
		missingSecondFactor.setRequestCache(new NullRequestCache());
		http.addFilterBefore(accountStateFilter, AuthorizationFilter.class);
		http.authorizeHttpRequests(requests -> requests
			.requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
			.requestMatchers("/actuator/**").denyAll()
			.requestMatchers(HttpMethod.GET, "/api/stadiums", "/api/stadiums/*", "/api/stadiums/*/reviews",
					"/api/stadiums/*/reviews/*", "/api/stadiums/*/reviews/*/photos/*", "/api/stadiums/*/statistics",
					"/api/environment")
			.permitAll()
			.requestMatchers(HttpMethod.POST, "/api/accounts", "/api/accounts/verifications",
					"/api/accounts/verification-links", "/api/session")
			.permitAll()
			.requestMatchers(HttpMethod.GET, "/api/session").permitAll()
			.requestMatchers(HttpMethod.POST, "/api/session/code", "/api/session/code/verification").authenticated()
			.requestMatchers(HttpMethod.POST, "/api/stadiums/*/reviews", "/api/reviews/*/reports").authenticated()
			.requestMatchers(HttpMethod.GET, "/api/account", "/api/account/reviews",
					"/api/account/reviews/*/photos/*")
			.authenticated()
			.requestMatchers(HttpMethod.DELETE, "/api/account/reviews/*").authenticated()
			.requestMatchers(HttpMethod.POST, "/api/account/deletion").authenticated()
			.requestMatchers("/api/moderation/**").access(moderators.hasRole("MODERATOR"))
			.requestMatchers("/api/admin/**").access(admins.hasRole("ADMIN"))
			.requestMatchers("/api/**").denyAll()
			.requestMatchers(HttpMethod.GET, "/**").permitAll()
			.requestMatchers(HttpMethod.HEAD, "/**").permitAll()
			.anyRequest().denyAll())
			.exceptionHandling(exceptions -> exceptions.accessDeniedHandler(missingSecondFactor))
			.csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokenRepository))
			.headers(headers -> headers.referrerPolicy(policy -> policy.policy(ReferrerPolicy.NO_REFERRER)))
			.logout(logout -> logout.logoutUrl("/api/session/logout")
				.addLogoutHandler(signOutLog)
				.deleteCookies("JSESSIONID")
				.logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
			.httpBasic(basic -> basic.disable())
			.formLogin(form -> form.disable());
		if (noIndex) {
			http.headers(headers -> headers.addHeaderWriter(new StaticHeadersWriter("X-Robots-Tag", "noindex, nofollow")));
		}
		return http.build();
	}

	/**
	 * Rules that ask for the password and the one-time code of a user holding this role, and only of them: a user
	 * without the role is refused without being invited to give a code.
	 */
	private static DefaultAuthorizationManagerFactory<RequestAuthorizationContext> secondFactorFor(String role) {
		return AuthorizationManagerFactories.<RequestAuthorizationContext>multiFactor()
			.when(authentication -> authentication != null && authentication.getAuthorities()
				.stream()
				.anyMatch(authority -> role.equals(authority.getAuthority())))
			.requireFactors(FactorGrantedAuthority.PASSWORD_AUTHORITY, FactorGrantedAuthority.OTT_AUTHORITY)
			.build();
	}

}
