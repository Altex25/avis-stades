package fr.nomadesduballon.avisstades;

import jakarta.servlet.http.Cookie;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * CSRF token given by the application itself, sent back as the PWA does. The test support of Spring Security would
 * replace the token repository for every test that shares the context.
 */
public final class RealCsrfToken {

	private RealCsrfToken() {
	}

	public static RequestPostProcessor from(MockMvcTester mvc) {
		Cookie token = mvc.get().uri("/api/session").exchange().getResponse().getCookie("XSRF-TOKEN");
		return request -> {
			request.setCookies(token);
			request.addHeader("X-XSRF-TOKEN", token.getValue());
			return request;
		};
	}

}
