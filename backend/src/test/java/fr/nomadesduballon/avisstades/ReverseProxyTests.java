package fr.nomadesduballon.avisstades;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "CC_REVERSE_PROXY_IPS=192.0.2.1")
class ReverseProxyTests {

	private final HttpClient http = HttpClient.newHttpClient();

	@LocalServerPort
	int port;

	@Test
	void sendsHstsAndSecureCookiesBehindTheTlsProxy() throws Exception {
		var response = send(request("/").header("X-Forwarded-Proto", "https").GET());

		assertThat(response.headers().firstValue("Strict-Transport-Security"))
			.hasValue("max-age=31536000 ; includeSubDomains");
		assertThat(response.headers().allValues("Set-Cookie"))
			.flatMap(HttpCookie::parse)
			.filteredOn((cookie) -> cookie.getName().equals("XSRF-TOKEN"))
			.singleElement()
			.satisfies((cookie) -> assertThat(cookie.getSecure()).isTrue());
	}

	@Test
	void limitsTheClientAddedLastByTheProxyWhateverAddressItForges() throws Exception {
		var csrfToken = csrfToken();

		for (int forged = 1; forged <= 10; forged++) {
			assertThat(requestVerificationLink(csrfToken, "198.51.100." + forged + ", 203.0.113.9")).isEqualTo(202);
		}

		assertThat(requestVerificationLink(csrfToken, "198.51.100.11, 203.0.113.9")).isEqualTo(429);
		assertThat(requestVerificationLink(csrfToken, "203.0.113.9, 203.0.113.10")).isEqualTo(202);
	}

	@Test
	void skipsTheLoadBalancersListedByCleverCloud() throws Exception {
		var csrfToken = csrfToken();

		for (int forged = 1; forged <= 10; forged++) {
			assertThat(requestVerificationLink(csrfToken, "198.51.100." + forged + ", 203.0.113.20, 192.0.2.1"))
				.isEqualTo(202);
		}

		assertThat(requestVerificationLink(csrfToken, "203.0.113.20, 192.0.2.1")).isEqualTo(429);
		assertThat(requestVerificationLink(csrfToken, "203.0.113.20, 203.0.113.21, 192.0.2.1")).isEqualTo(202);
	}

	private int requestVerificationLink(String csrfToken, String forwardedFor) throws Exception {
		var request = request("/api/accounts/verification-links").header("X-Forwarded-For", forwardedFor)
			.header("Cookie", "XSRF-TOKEN=" + csrfToken)
			.header("X-XSRF-TOKEN", csrfToken)
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"personne@example.org\"}"));
		return send(request).statusCode();
	}

	private String csrfToken() throws Exception {
		return send(request("/").GET()).headers()
			.allValues("Set-Cookie")
			.stream()
			.flatMap((header) -> HttpCookie.parse(header).stream())
			.filter((cookie) -> cookie.getName().equals("XSRF-TOKEN"))
			.map(HttpCookie::getValue)
			.findFirst()
			.orElseThrow();
	}

	private HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/avis-stades" + path));
	}

	private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
		return http.send(request.build(), BodyHandlers.ofString());
	}

}
