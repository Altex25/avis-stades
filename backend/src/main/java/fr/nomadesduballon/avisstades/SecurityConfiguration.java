package fr.nomadesduballon.avisstades;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

/**
 * HTTP security of the single deployable: the health probe, the read-only catalogue and the registration
 * endpoints are public, the PWA is served on {@code GET}, and every other request is denied. A test environment
 * asks search engines not to index it.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, @Value("${app.environment.no-index:false}") boolean noIndex) {
		http.authorizeHttpRequests(requests -> requests
			.requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
			.requestMatchers("/actuator/**").denyAll()
			.requestMatchers(HttpMethod.GET, "/api/stadiums", "/api/environment").permitAll()
			.requestMatchers(HttpMethod.POST, "/api/accounts", "/api/accounts/verifications",
					"/api/accounts/verification-links")
			.permitAll()
			.requestMatchers("/api/**").denyAll()
			.requestMatchers(HttpMethod.GET, "/**").permitAll()
			.requestMatchers(HttpMethod.HEAD, "/**").permitAll()
			.anyRequest().denyAll())
			.csrf(csrf -> csrf.spa())
			.headers(headers -> headers.referrerPolicy(policy -> policy.policy(ReferrerPolicy.NO_REFERRER)))
			.httpBasic(basic -> basic.disable())
			.formLogin(form -> form.disable());
		if (noIndex) {
			http.headers(headers -> headers.addHeaderWriter(new StaticHeadersWriter("X-Robots-Tag", "noindex, nofollow")));
		}
		return http.build();
	}

}
