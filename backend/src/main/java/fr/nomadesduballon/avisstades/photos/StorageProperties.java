package fr.nomadesduballon.avisstades.photos;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Object storage that keeps the photos; an empty endpoint means none.
 *
 * @param endpoint address of the S3 API
 * @param region region expected by the storage in signatures
 * @param bucket private bucket of the photos
 * @param accessKey identifier of the access key
 * @param secretKey secret of the access key
 */
@ConfigurationProperties("app.storage.s3")
record StorageProperties(String endpoint, String region, String bucket, String accessKey, String secretKey) {

	boolean complete() {
		return !endpoint.isBlank() && !bucket.isBlank() && !accessKey.isBlank() && !secretKey.isBlank();
	}

	@Override
	public String toString() {
		return "StorageProperties[endpoint=%s, bucket=%s]".formatted(endpoint, bucket);
	}

}
