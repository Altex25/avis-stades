package fr.nomadesduballon.avisstades;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import com.jayway.jsonpath.JsonPath;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

/**
 * Object storage started in a container for the tests that keep photos, prepared as {@code infra/garage/init.sh} does.
 */
@TestConfiguration(proxyBeanMethods = false)
public class GarageConfiguration {

	private static final String TOKEN = "test-only-token";

	private static final String BUCKET = "photos";

	private static final String ACCESS_KEY = "GK303158f41ba38b90bbc59844";

	private static final String SECRET_KEY = "106cca8fb89d3fc8481d2c95dbf7a08a1989cffda290edeaed93820a1d46b773";

	@Bean(destroyMethod = "stop")
	GenericContainer<?> garage() {
		GenericContainer<?> garage = new GenericContainer<>("dxflrs/garage:v2.4.1").withExposedPorts(3900, 3903)
			.withEnv("GARAGE_RPC_SECRET", "0".repeat(64))
			.withEnv("GARAGE_ADMIN_TOKEN", TOKEN)
			.withCopyFileToContainer(MountableFile.forHostPath("../infra/garage/garage.toml"), "/etc/garage.toml")
			.waitingFor(Wait.forHttp("/v2/GetClusterHealth")
				.forPort(3903)
				.withHeader("Authorization", "Bearer " + TOKEN));
		garage.start();
		String admin = "http://%s:%d".formatted(garage.getHost(), garage.getMappedPort(3903));
		String node = JsonPath.read(call(admin + "/v2/GetClusterStatus", null), "$.nodes[0].id");
		call(admin + "/v2/UpdateClusterLayout",
				"{\"roles\":[{\"id\":\"%s\",\"zone\":\"dc1\",\"capacity\":1073741824,\"tags\":[]}]}".formatted(node));
		call(admin + "/v2/ApplyClusterLayout", "{\"version\":1}");
		call(admin + "/v2/ImportKey", "{\"accessKeyId\":\"%s\",\"secretAccessKey\":\"%s\",\"name\":\"tests\"}"
			.formatted(ACCESS_KEY, SECRET_KEY));
		String bucket = JsonPath.read(call(admin + "/v2/CreateBucket", "{\"globalAlias\":\"%s\"}".formatted(BUCKET)),
				"$.id");
		call(admin + "/v2/AllowBucketKey",
				"{\"bucketId\":\"%s\",\"accessKeyId\":\"%s\",\"permissions\":{\"read\":true,\"write\":true,\"owner\":false}}"
					.formatted(bucket, ACCESS_KEY));
		return garage;
	}

	@Bean
	DynamicPropertyRegistrar storageProperties(GenericContainer<?> garage) {
		return registry -> {
			registry.add("app.storage.s3.endpoint",
					() -> "http://%s:%d".formatted(garage.getHost(), garage.getMappedPort(3900)));
			registry.add("app.storage.s3.region", () -> "garage");
			registry.add("app.storage.s3.bucket", () -> BUCKET);
			registry.add("app.storage.s3.access-key", () -> ACCESS_KEY);
			registry.add("app.storage.s3.secret-key", () -> SECRET_KEY);
		};
	}

	private static String call(String address, String body) {
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(address))
			.header("Authorization", "Bearer " + TOKEN)
			.header("Content-Type", "application/json");
		if (body != null) {
			request.POST(HttpRequest.BodyPublishers.ofString(body));
		}
		try (HttpClient client = HttpClient.newHttpClient()) {
			HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() != 200) {
				throw new IllegalStateException(address + " answered " + response.statusCode() + " " + response.body());
			}
			return response.body();
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(ex);
		}
	}

}
