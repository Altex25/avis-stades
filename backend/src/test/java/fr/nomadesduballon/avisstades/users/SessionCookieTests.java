package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;

import fr.nomadesduballon.avisstades.TestcontainersConfiguration;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "CC_REVERSE_PROXY_IPS=192.0.2.1")
class SessionCookieTests {

	private static final String EMAIL = "julien.cookie@example.org";

	private static final String PASSWORD = "Tribune-Nord7";

	private final HttpClient http = HttpClient.newHttpClient();

	@LocalServerPort
	int port;

	@Autowired
	AccountRepository accounts;

	@Autowired
	PasswordEncoder passwordEncoder;

	@AfterEach
	void deleteAccounts() {
		accounts.deleteAll();
	}

	@Test
	void carriesTheSessionInAnHttpOnlySecureSameSiteCookieBehindTheTlsProxy() throws Exception {
		Account account = Account.register("JulienCookie", EMAIL, passwordEncoder.encode(PASSWORD), "2026-12-01",
				Instant.now());
		account.verify(Instant.now());
		accounts.save(account);
		String csrfToken = http.send(request("/").GET().build(), BodyHandlers.discarding())
			.headers()
			.allValues("Set-Cookie")
			.stream()
			.flatMap(header -> HttpCookie.parse(header).stream())
			.filter(cookie -> cookie.getName().equals("XSRF-TOKEN"))
			.map(HttpCookie::getValue)
			.findFirst()
			.orElseThrow();

		var response = http.send(request("/api/session").header("X-Forwarded-Proto", "https")
			.header("Cookie", "XSRF-TOKEN=" + csrfToken)
			.header("X-XSRF-TOKEN", csrfToken)
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers
				.ofString("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(EMAIL, PASSWORD)))
			.build(), BodyHandlers.discarding());

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.headers().allValues("Set-Cookie")).filteredOn(header -> header.startsWith("JSESSIONID="))
			.singleElement()
			.satisfies(header -> assertThat(header).containsIgnoringCase("; Secure")
				.containsIgnoringCase("; HttpOnly")
				.containsIgnoringCase("; SameSite=Lax"));
	}

	private HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/avis-stades" + path));
	}

}
