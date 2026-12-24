package fr.nomadesduballon.avisstades.users;

import java.time.Clock;

import jakarta.servlet.Filter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.logout.LogoutHandler;

/**
 * Password hashing and checking. Hashing uses bcrypt behind a delegating encoder, whose stored prefix allows a later
 * change of algorithm without resetting existing accounts. The check tells that an account is unverified only after
 * its password has been proved, so that nobody learns the state of an account they cannot sign in to. Sign-outs are
 * logged with the account identifier. Password attempts share one slowdown, whether they sign in or confirm a deletion. The filter that applies the stored state of the account to every API request
 * is given to the security filter chain only, not registered a second time as a servlet filter.
 */
@Configuration(proxyBeanMethods = false)
class UsersConfiguration {

	@Bean
	PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

	@Bean
	AuthenticationManager authenticationManager(AccountRepository accounts, PasswordEncoder passwordEncoder) {
		DaoAuthenticationProvider provider = new DaoAuthenticationProvider(new AccountDetailsService(accounts));
		provider.setPasswordEncoder(passwordEncoder);
		provider.setPreAuthenticationChecks(account -> {
		});
		provider.setPostAuthenticationChecks(account -> {
			if (!account.isEnabled()) {
				throw new DisabledException("Unverified account");
			}
		});
		return new ProviderManager(provider);
	}

	@Bean
	LoginThrottle loginThrottle(Clock clock) {
		return new LoginThrottle(clock);
	}

	@Bean
	Filter accountStateFilter(AccountRepository accounts) {
		return new AccountStateFilter(accounts);
	}

	@Bean
	FilterRegistrationBean<Filter> accountStateFilterRegistration(
			@Qualifier("accountStateFilter") Filter accountStateFilter) {
		FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>(accountStateFilter);
		registration.setEnabled(false);
		return registration;
	}

	@Bean
	LogoutHandler signOutLog() {
		Logger logger = LoggerFactory.getLogger(SessionController.class);
		return (request, response, authentication) -> {
			if (authentication != null) {
				logger.info("Signed out account {}", authentication.getName());
			}
		};
	}

}
