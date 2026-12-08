package fr.nomadesduballon.avisstades;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

/**
 * HTTP security of the single deployable: the health probe, the read-only catalogue, the registration and sign-in
 * endpoints are public, the PWA is served on {@code GET}, and every other request is denied. The CSRF token is kept
 * in a cookie readable by the PWA, and renewed on sign-in. Signing out invalidates the session, deletes its cookie
 * and answers without content. A test environment asks search engines not to index it.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

	@Bean
	CsrfTokenRepository csrfTokenRepository() {
		return CookieCsrfTokenRepository.withHttpOnlyFalse();
	}

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, CsrfTokenRepository csrfTokenRepository,
			LogoutHandler signOutLog, @Value("${app.environment.no-index:false}") boolean noIndex) {
		http.authorizeHttpRequests(requests -> requests
			.requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
			.requestMatchers("/actuator/**").denyAll()
			.requestMatchers(HttpMethod.GET, "/api/stadiums", "/api/environment").permitAll()
			.requestMatchers(HttpMethod.POST, "/api/accounts", "/api/accounts/verifications",
					"/api/accounts/verification-links", "/api/session")
			.permitAll()
			.requestMatchers(HttpMethod.GET, "/api/session").permitAll()
			.requestMatchers("/api/**").denyAll()
			.requestMatchers(HttpMethod.GET, "/**").permitAll()
			.requestMatchers(HttpMethod.HEAD, "/**").permitAll()
			.anyRequest().denyAll())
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

}
