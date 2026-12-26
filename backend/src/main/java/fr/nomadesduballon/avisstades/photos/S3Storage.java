package fr.nomadesduballon.avisstades.photos;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * Files in a private bucket of any storage that speaks S3. Without configuration, writing fails and nothing is signed.
 * Errors never carry the access key.
 */
@Component
@EnableConfigurationProperties(StorageProperties.class)
class S3Storage {

	private static final Logger LOGGER = LoggerFactory.getLogger(S3Storage.class);

	private final String bucket;

	private final S3Client client;

	private final S3Presigner signer;

	S3Storage(StorageProperties properties) {
		this.bucket = properties.bucket();
		if (!properties.complete()) {
			LOGGER.warn("No object storage is set up: photos are refused");
			this.client = null;
			this.signer = null;
			return;
		}
		URI endpoint = URI.create(properties.endpoint());
		Region region = Region.of(properties.region());
		StaticCredentialsProvider credentials = StaticCredentialsProvider
			.create(AwsBasicCredentials.create(properties.accessKey(), properties.secretKey()));
		this.client = S3Client.builder()
			.endpointOverride(endpoint)
			.region(region)
			.credentialsProvider(credentials)
			.forcePathStyle(true)
			.requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
			.responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
			.httpClientBuilder(UrlConnectionHttpClient.builder()
				.connectionTimeout(Duration.ofSeconds(5))
				.socketTimeout(Duration.ofSeconds(15)))
			.overrideConfiguration(override -> override.apiCallTimeout(Duration.ofSeconds(20)))
			.build();
		this.signer = S3Presigner.builder()
			.endpointOverride(endpoint)
			.region(region)
			.credentialsProvider(credentials)
			.serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
			.build();
	}

	/**
	 * Writes a WebP file.
	 */
	void put(String name, byte[] content) {
		if (client == null) {
			throw new PhotosUnavailableException("No object storage is set up");
		}
		try {
			client.putObject(request -> request.bucket(bucket).key(name).contentType("image/webp"),
					RequestBody.fromBytes(content));
		}
		catch (SdkException ex) {
			throw new PhotosUnavailableException("The object storage refused a file", ex);
		}
	}

	/**
	 * Erases files one by one; those that do not exist are ignored.
	 */
	void delete(Collection<String> names) {
		if (client == null) {
			return;
		}
		try {
			names.forEach(name -> client.deleteObject(request -> request.bucket(bucket).key(name)));
		}
		catch (SdkException ex) {
			throw new PhotosUnavailableException("The object storage did not erase a file", ex);
		}
	}

	/**
	 * Gives every file, by groups of a thousand at most.
	 */
	void list(Consumer<List<StoredFile>> group) {
		if (client == null) {
			return;
		}
		try {
			client.listObjectsV2Paginator(request -> request.bucket(bucket))
				.forEach(page -> group.accept(page.contents()
					.stream()
					.map(file -> new StoredFile(file.key(), file.lastModified()))
					.toList()));
		}
		catch (SdkException ex) {
			throw new PhotosUnavailableException("The object storage did not list its files", ex);
		}
	}

	/**
	 * Address that lets anyone read a file for a while, without asking the storage.
	 */
	Optional<URI> sign(String name, Duration life) {
		if (signer == null) {
			return Optional.empty();
		}
		return Optional.of(URI.create(signer
			.presignGetObject(request -> request.signatureDuration(life)
				.getObjectRequest(object -> object.bucket(bucket).key(name)))
			.url()
			.toString()));
	}

	@PreDestroy
	void close() {
		if (client != null) {
			client.close();
			signer.close();
		}
	}

	/**
	 * File of the bucket.
	 */
	record StoredFile(String name, Instant modifiedAt) {
	}

}
