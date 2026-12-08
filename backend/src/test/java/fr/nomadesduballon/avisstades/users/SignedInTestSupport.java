package fr.nomadesduballon.avisstades.users;

import java.util.Arrays;

import jakarta.servlet.http.Cookie;

import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import fr.nomadesduballon.avisstades.MutableClock;

/**
 * Creates accounts and signs them in through the API, as a browser would: the requested session identifier is the
 * one of the session sent, and every write carries the CSRF cookie and header.
 */
class SignedInTestSupport {

	static final String PASSWORD = "Tribune-Nord7";

	private final MockMvcTester mvc;

	private final AccountRepository accounts;

	private final PasswordEncoder passwordEncoder;

	private final MutableClock clock;

	private final String client;

	SignedInTestSupport(MockMvcTester mvc, AccountRepository accounts, PasswordEncoder passwordEncoder,
			MutableClock clock, String client) {
		this.mvc = mvc;
		this.accounts = accounts;
		this.passwordEncoder = passwordEncoder;
		this.clock = clock;
		this.client = client;
	}

	Account createAccount(String pseudo, String email, boolean verified, AccountRole role) {
		Account account = Account.register(pseudo, email, passwordEncoder.encode(PASSWORD), "2026-12-01",
				clock.instant());
		if (verified) {
			account.verify(clock.instant());
		}
		account.changeRole(role);
		return accounts.save(account);
	}

	MvcTestResult signIn(String email, String password, MockHttpSession session) {
		return signIn(email, password, session, csrfCookie());
	}

	MvcTestResult signIn(String email, String password, MockHttpSession session, Cookie csrf) {
		return mvc.post()
			.uri("/api/session")
			.with(request -> {
				request.setRemoteAddr(client);
				request.setRequestedSessionId(session.getId());
				return request;
			})
			.session(session)
			.cookie(csrf)
			.header("X-XSRF-TOKEN", csrf.getValue())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password))
			.exchange();
	}

	MvcTestResult post(String uri, String json, MockHttpSession session, Cookie csrf) {
		return mvc.post()
			.uri(uri)
			.with(request -> {
				request.setRemoteAddr(client);
				request.setRequestedSessionId(session.getId());
				return request;
			})
			.session(session)
			.cookie(csrf)
			.header("X-XSRF-TOKEN", csrf.getValue())
			.contentType(MediaType.APPLICATION_JSON)
			.content(json)
			.exchange();
	}

	MvcTestResult currentSession(MockHttpSession session) {
		return mvc.get().uri("/api/session").session(session).exchange();
	}

	Cookie csrfCookie() {
		return mvc.get().uri("/").exchange().getResponse().getCookie("XSRF-TOKEN");
	}

	static MockHttpSession session(MvcTestResult result) {
		return (MockHttpSession) result.getRequest().getSession(false);
	}

	static Cookie renewedCsrfCookie(MvcTestResult result) {
		return Arrays.stream(result.getResponse().getCookies())
			.filter(cookie -> cookie.getName().equals("XSRF-TOKEN"))
			.reduce((first, second) -> second)
			.orElseThrow();
	}

	static SecurityContext securityContext(MockHttpSession session) {
		return (SecurityContext) session
			.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
	}

}
