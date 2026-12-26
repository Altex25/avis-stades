package fr.nomadesduballon.avisstades.stadiums;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import com.jayway.jsonpath.JsonPath;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import fr.nomadesduballon.avisstades.GarageConfiguration;
import fr.nomadesduballon.avisstades.RealCsrfToken;
import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.photos.JpegSamples;
import fr.nomadesduballon.avisstades.photos.PhotoFormat;
import fr.nomadesduballon.avisstades.photos.PhotoStore;
import fr.nomadesduballon.avisstades.photos.PhotosUnavailableException;
import fr.nomadesduballon.avisstades.reviews.ReviewSamples;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

/**
 * Photo of a stadium, from the administration to the public page and the object storage.
 */
@Import({ TestcontainersConfiguration.class, GarageConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class StadiumPhotoTests {

	private static final String LENS = "stade-bollaert-delelis";

	private static final byte[] PHOTO = JpegSamples.withPosition(JpegSamples.jpeg(1600, 1000));

	private static final String CREDIT = """
			{"author":"Marie Dupont","licence":"CC_BY_SA_4_0","source":"https://example.org/lens","framing":"TOP"}""";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	DataSource dataSource;

	@Autowired
	StadiumPhotos photos;

	@Autowired
	StadiumPhotoCleanup cleanup;

	@MockitoSpyBean
	PhotoStore store;

	ReviewSamples samples;

	UUID admin;

	@BeforeEach
	void createAdministrator() {
		samples = new ReviewSamples(jdbc);
		clear();
		admin = samples.account();
	}

	@AfterEach
	void clear() {
		jdbc.sql("DELETE FROM stadium_photo").update();
		jdbc.sql("DELETE FROM stadium_photo_change").update();
		samples.clear();
	}

	@Test
	void showsThePhotoOnThePage(CapturedOutput output) throws Exception {
		assertThat(page()).bodyJson().extractingPath("$.photo").isNull();

		assertThat(save(CREDIT, PHOTO)).hasStatus(HttpStatus.OK);

		MvcTestResult page = page();
		assertThat(this.<String>read(page, "$.photo.author")).isEqualTo("Marie Dupont");
		assertThat(this.<String>read(page, "$.photo.licence")).isEqualTo("CC_BY_SA_4_0");
		assertThat(this.<String>read(page, "$.photo.source")).isEqualTo("https://example.org/lens");
		assertThat(this.<String>read(page, "$.photo.framing")).isEqualTo("TOP");
		for (String size : List.of("small", "large")) {
			String address = read(page, "$.photo." + size);
			assertThat(address).contains("X-Amz-Expires=3600");
			HttpResponse<byte[]> file = fetch(address);
			assertThat(file.statusCode()).isEqualTo(200);
			assertThat(new String(file.body(), StandardCharsets.ISO_8859_1)).startsWith("RIFF").doesNotContain("Exif");
		}
		assertThat(output.getAll()).contains(admin.toString())
			.doesNotContain("Marie Dupont", "example.org/lens", "X-Amz-Signature");
	}

	@Test
	void replacesThePhoto() throws Exception {
		save(CREDIT, PHOTO);
		String former = read(page(), "$.photo.large");

		MvcTestResult replaced = save(CREDIT, JpegSamples.jpeg(1200, 800));

		assertThat(this.<String>read(replaced, "$.lastChange.action")).isEqualTo("REPLACED");
		assertThat(fetch(read(page(), "$.photo.large")).statusCode()).isEqualTo(200);
		assertThat(erased(former)).isTrue();
	}

	@Test
	void correctsTheCreditWithoutANewPhoto() {
		save(CREDIT, PHOTO);
		UUID key = key();

		MvcTestResult corrected = save("{\"author\":\"Paul\",\"licence\":\"PERMISSION\"}", null);

		assertThat(corrected).hasStatus(HttpStatus.OK);
		assertThat(this.<String>read(corrected, "$.photo.author")).isEqualTo("Paul");
		assertThat(this.<String>read(corrected, "$.photo.source")).isNull();
		assertThat(this.<String>read(corrected, "$.photo.framing")).isEqualTo("MIDDLE");
		assertThat(key()).isEqualTo(key);
		save("{\"author\":\"Paul\",\"licence\":\"PERMISSION\"}", null);
		assertThat(actions()).containsExactly("ADDED", "EDITED");
	}

	@Test
	void keepsTheFormerPhotoWhenTheNewOneIsRefused() throws Exception {
		save(CREDIT, PHOTO);
		UUID key = key();

		assertError(save(CREDIT, JpegSamples.png(1600, 1000)), "photo", "invalid");
		assertError(save(CREDIT, JpegSamples.jpeg(1601, 1000)), "photo", "too-large");
		assertError(save(CREDIT, JpegSamples.jpeg(1100, 800)), "photo", "too-small");
		assertError(save(CREDIT, JpegSamples.jpeg(1200, 1600)), "photo", "not-landscape");
		assertError(save("{\"licence\":\"PERMISSION\"}", PHOTO), "author", "required");

		assertThat(key()).isEqualTo(key);
		assertThat(fetch(read(page(), "$.photo.large")).statusCode()).isEqualTo(200);
		assertThat(actions()).containsExactly("ADDED");
	}

	@Test
	void requiresAPhotoTheFirstTime() {
		MvcTestResult refused = save("{\"author\":\"Paul\"}", null);

		assertThat(refused).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(this.<List<String>>read(refused, "$.errors[*].field")).containsExactly("photo", "licence");
		assertThat(save("{\"licence\":\"UNKNOWN\"}", PHOTO)).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void removesThePhoto() throws Exception {
		save(CREDIT, PHOTO);
		String former = read(page(), "$.photo.large");

		MvcTestResult removed = remove();
		assertThat(removed).hasStatus(HttpStatus.OK);
		assertThat(removed).bodyJson().extractingPath("$.photo").isNull();
		assertThat(remove()).hasStatus(HttpStatus.OK);

		assertThat(actions()).containsExactly("ADDED", "REMOVED");
		assertThat(page()).bodyJson().extractingPath("$.photo").isNull();
		assertThat(erased(former)).isTrue();
	}

	@Test
	void answers503WithoutStorage() {
		doThrow(mock(PhotosUnavailableException.class)).when(store).store(any(), any());

		MvcTestResult refused = save(CREDIT, PHOTO);

		assertThat(refused).hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("photos-unavailable");
		assertThat(actions()).isEmpty();
	}

	@Test
	void refusesASecondUploadMeanwhile() throws Exception {
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch finish = new CountDownLatch(1);
		doAnswer(call -> {
			started.countDown();
			finish.await(10, TimeUnit.SECONDS);
			return call.callRealMethod();
		}).when(store).store(any(), eq(PhotoFormat.BANNER));
		CompletableFuture<MvcTestResult> first = CompletableFuture.supplyAsync(() -> save(CREDIT, PHOTO));
		assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();

		assertThat(save(CREDIT, PHOTO)).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);

		finish.countDown();
		assertThat(first.get(20, TimeUnit.SECONDS)).hasStatus(HttpStatus.OK);
		assertThat(save(CREDIT, PHOTO)).hasStatus(HttpStatus.OK);
	}

	@Test
	void protectsTheFilesFromTheNightlyCleanup() {
		save(CREDIT, PHOTO);
		UUID key = key();

		assertThat(photos.used(List.of(key, UUID.randomUUID()))).isEqualTo(Set.of(key));
		assertThat(photos.used(List.of())).isEmpty();
	}

	@Test
	void listsTheStadiumsWithAndWithoutAPhoto() {
		MvcTestResult before = administer("/api/admin/stadiums");
		assertThat(this.<Integer>read(before, "$.withPhoto")).isZero();
		save(CREDIT, PHOTO);

		MvcTestResult all = administer("/api/admin/stadiums");
		MvcTestResult found = administer("/api/admin/stadiums?q=bollaert");

		assertThat(this.<Integer>read(all, "$.withPhoto")).isEqualTo(1);
		assertThat(this.<Integer>read(all, "$.total")).isEqualTo(this.<List<?>>read(all, "$.stadiums").size());
		assertThat(this.<List<String>>read(all, "$.stadiums[?(@.hasPhoto == true)].slug")).containsExactly(LENS);
		assertThat(this.<List<String>>read(found, "$.stadiums[*].slug")).containsExactly(LENS);
		assertThat(this.<Integer>read(found, "$.total")).isEqualTo(this.<Integer>read(all, "$.total"));
	}

	@Test
	void saysWhoChangedThePhoto() {
		assertThat(administer("/api/admin/stadiums/" + LENS)).bodyJson().extractingPath("$.lastChange").isNull();
		save(CREDIT, PHOTO);

		MvcTestResult stadium = administer("/api/admin/stadiums/" + LENS);

		assertThat(this.<String>read(stadium, "$.name")).isEqualTo("Stade Bollaert-Delelis");
		assertThat(this.<String>read(stadium, "$.lastChange.authorPseudo")).startsWith("S");
		assertThat(Instant.parse(this.<String>read(stadium, "$.lastChange.changedAt"))).isBefore(Instant.now().plusSeconds(1));
	}

	@Test
	void forgetsADeletedAccount() {
		save(CREDIT, PHOTO);
		UUID stadium = samples.stadiumId(LENS);

		cleanup.forget(admin);
		assertThat(authorsOfChanges()).containsOnlyNulls().hasSize(1);
		assertThat(administer("/api/admin/stadiums/" + LENS)).bodyJson().extractingPath("$.lastChange.authorPseudo").isNull();

		jdbc.sql("INSERT INTO stadium_photo_change VALUES (gen_random_uuid(), :stadium, gen_random_uuid(), 'EDITED', now())")
			.param("stadium", stadium)
			.update();
		remove();
		cleanup.catchUpEachNight();
		assertThat(authorsOfChanges()).containsExactlyInAnyOrder(null, null, admin);
	}

	@Test
	void doesNotKnowAnotherStadium() {
		assertThat(administer("/api/admin/stadiums/unknown")).hasStatus(HttpStatus.NOT_FOUND)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("stadium-not-found");
		assertThat(send("unknown", CREDIT, PHOTO)).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void readsAStadiumWithOneConnectionAtATime() {
		save(CREDIT, PHOTO);
		HikariDataSource shared = (HikariDataSource) dataSource;
		try (HikariDataSource single = new HikariDataSource()) {
			single.setJdbcUrl(shared.getJdbcUrl());
			single.setUsername(shared.getUsername());
			single.setPassword(shared.getPassword());
			single.setMaximumPoolSize(1);
			single.setConnectionTimeout(500);
			JdbcClient client = JdbcClient.create(single);

			assertThat(new StadiumCatalogue(client, new StadiumPhotos(client, store)).find(LENS)).get()
				.extracting(StadiumDetails::photo)
				.isNotNull();
		}
	}

	private MvcTestResult page() {
		return mvc.get().uri("/api/stadiums/" + LENS).exchange();
	}

	private MvcTestResult administer(String address) {
		return mvc.get().uri(address).with(administrator()).exchange();
	}

	private MvcTestResult save(String credit, byte[] photo) {
		return send(LENS, credit, photo);
	}

	private MvcTestResult send(String slug, String credit, byte[] photo) {
		MockMvcTester.MockMultipartMvcRequestBuilder request = mvc.put()
			.multipart()
			.uri("/api/admin/stadiums/{slug}/photo", slug)
			.with(administrator())
			.with(RealCsrfToken.from(mvc));
		request.file(new MockMultipartFile("credit", "", MediaType.APPLICATION_JSON_VALUE,
				credit.getBytes(StandardCharsets.UTF_8)));
		if (photo != null) {
			request.file(new MockMultipartFile("photo", "photo.jpg", MediaType.IMAGE_JPEG_VALUE, photo));
		}
		return request.exchange();
	}

	private MvcTestResult remove() {
		return mvc.delete()
			.uri("/api/admin/stadiums/{slug}/photo", LENS)
			.with(administrator())
			.with(RealCsrfToken.from(mvc))
			.exchange();
	}

	private RequestPostProcessor administrator() {
		return user(admin.toString()).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"),
				FactorGrantedAuthority.fromAuthority(FactorGrantedAuthority.PASSWORD_AUTHORITY),
				FactorGrantedAuthority.fromAuthority(FactorGrantedAuthority.OTT_AUTHORITY));
	}

	private void assertError(MvcTestResult result, String field, String code) {
		assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(this.<List<String>>read(result, "$.errors[*].field")).containsExactly(field);
		assertThat(this.<List<String>>read(result, "$.errors[*].code")).containsExactly(code);
	}

	private UUID key() {
		return jdbc.sql("SELECT photo_key FROM stadium_photo").query(UUID.class).single();
	}

	private List<String> actions() {
		return jdbc.sql("SELECT action FROM stadium_photo_change ORDER BY changed_at").query(String.class).list();
	}

	private List<UUID> authorsOfChanges() {
		return jdbc.sql("SELECT author_id FROM stadium_photo_change")
			.query((row, index) -> row.getObject("author_id", UUID.class))
			.list();
	}

	private <V> V read(MvcTestResult result, String path) {
		try {
			return JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), path);
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static boolean erased(String address) throws IOException, InterruptedException {
		for (int attempt = 0; attempt < 50; attempt++) {
			if (fetch(address).statusCode() == 404) {
				return true;
			}
			Thread.sleep(100);
		}
		return false;
	}

	private static HttpResponse<byte[]> fetch(String address) throws IOException, InterruptedException {
		try (HttpClient client = HttpClient.newHttpClient()) {
			return client.send(HttpRequest.newBuilder(URI.create(address)).build(),
					HttpResponse.BodyHandlers.ofByteArray());
		}
	}

}
