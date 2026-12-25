package fr.nomadesduballon.avisstades;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * Shares the context of {@link ReverseProxyTests}, hence the same property.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "CC_REVERSE_PROXY_IPS=192.0.2.1")
class CompressionTests {

	@LocalServerPort
	int port;

	@Test
	void compressesTheCatalogue() throws Exception {
		var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/avis-stades/api/stadiums"))
			.header("Accept-Encoding", "gzip")
			.build();

		var response = HttpClient.newHttpClient().send(request, BodyHandlers.discarding());

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.headers().firstValue("Content-Encoding")).hasValue("gzip");
	}

}
