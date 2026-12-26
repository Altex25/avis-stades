package fr.nomadesduballon.avisstades.photos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import fr.nomadesduballon.avisstades.GarageConfiguration;
import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.photos.PhotoConverter.ConvertedPhoto;
import fr.nomadesduballon.avisstades.photos.PhotoStore.StoredPhoto;

/**
 * Photos in a real object storage, read as a browser does.
 */
@Import({ TestcontainersConfiguration.class, GarageConfiguration.class })
@SpringBootTest
class PhotoStoreTests {

	@Autowired
	PhotoStore store;

	@Autowired
	PlatformTransactionManager transactions;

	@Test
	void storesBothSizes() throws Exception {
		StoredPhoto photo = store.store(JpegSamples.withPosition(JpegSamples.jpeg(1200, 900)));

		assertThat(photo.width()).isEqualTo(1200);
		assertThat(photo.height()).isEqualTo(900);
		HttpResponse<byte[]> small = read(store.thumbnail(photo.key()).orElseThrow());
		HttpResponse<byte[]> large = read(store.full(photo.key()).orElseThrow());
		assertThat(small.body().length).isLessThan(large.body().length);
		for (HttpResponse<byte[]> file : List.of(small, large)) {
			assertThat(file.statusCode()).isEqualTo(200);
			assertThat(file.headers().firstValue("Content-Type")).hasValue("image/webp");
			assertThat(new String(file.body(), StandardCharsets.ISO_8859_1)).startsWith("RIFF")
				.doesNotContain("Exif", "EXIF");
		}
	}

	@Test
	void refusesAnUnsignedAddress() throws Exception {
		URI signed = store.full(store.store(JpegSamples.jpeg(20, 20)).key()).orElseThrow();

		assertThat(read(URI.create(signed.toString().replaceAll("\\?.*", ""))).statusCode()).isEqualTo(403);
	}

	@Test
	void limitsTheLifeOfAddresses() {
		UUID key = UUID.randomUUID();

		assertThat(store.thumbnail(key).orElseThrow().getQuery()).contains("X-Amz-Expires=3600");
		assertThat(store.full(key).orElseThrow().getQuery()).contains("X-Amz-Expires=300");
		assertThat(store.full(key, Duration.ofHours(1)).orElseThrow().getQuery()).contains("X-Amz-Expires=3600");
	}

	@Test
	void erasesDiscardedPhotosOnceTheTransactionIsCommitted() throws Exception {
		StoredPhoto photo = store.store(JpegSamples.jpeg(20, 20));
		URI address = store.full(photo.key()).orElseThrow();

		new TransactionTemplate(transactions).executeWithoutResult(status -> {
			store.discard(List.of(photo.key()));
			status.setRollbackOnly();
		});
		Thread.sleep(300);
		assertThat(read(address).statusCode()).isEqualTo(200);

		new TransactionTemplate(transactions).executeWithoutResult(status -> store.discard(List.of(photo.key())));
		for (int attempt = 0; attempt < 50 && read(address).statusCode() != 404; attempt++) {
			Thread.sleep(100);
		}
		assertThat(read(address).statusCode()).isEqualTo(404);
	}

	@Test
	void failsClearlyWithoutStorage() {
		S3Storage none = new S3Storage(new StorageProperties("", "", "", "", ""));
		PhotoConverter converter = mock(PhotoConverter.class);
		when(converter.convert(any(), any())).thenReturn(new ConvertedPhoto(new byte[1], new byte[1], 1, 1));
		StoredPhotos photos = new StoredPhotos(converter, none);

		assertThatExceptionOfType(PhotosUnavailableException.class).isThrownBy(() -> photos.store(new byte[1]));
		assertThat(photos.thumbnail(UUID.randomUUID())).isEmpty();
		assertThat(photos.full(UUID.randomUUID())).isEmpty();
	}

	@Test
	void leavesNoHalfStoredPhoto() {
		S3Storage storage = mock(S3Storage.class);
		PhotoConverter converter = mock(PhotoConverter.class);
		when(converter.convert(any(), any())).thenReturn(new ConvertedPhoto(new byte[1], new byte[1], 1, 1));
		doThrow(new PhotosUnavailableException("down")).when(storage).put(endsWith("large.webp"), any());

		assertThatExceptionOfType(PhotosUnavailableException.class)
			.isThrownBy(() -> new StoredPhotos(converter, storage).store(new byte[1]));

		verify(storage, timeout(2000)).delete(anyCollection());
	}

	private static HttpResponse<byte[]> read(URI address) throws IOException, InterruptedException {
		try (HttpClient client = HttpClient.newHttpClient()) {
			return client.send(HttpRequest.newBuilder(address).timeout(Duration.ofSeconds(5)).build(),
					HttpResponse.BodyHandlers.ofByteArray());
		}
	}

}
