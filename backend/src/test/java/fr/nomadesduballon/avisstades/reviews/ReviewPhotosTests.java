package fr.nomadesduballon.avisstades.reviews;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.jayway.jsonpath.JsonPath;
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

import fr.nomadesduballon.avisstades.GarageConfiguration;
import fr.nomadesduballon.avisstades.RealCsrfToken;
import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.photos.JpegSamples;
import fr.nomadesduballon.avisstades.photos.PhotoStore;

/**
 * Photos of a review, from the request to the object storage.
 */
@Import({ TestcontainersConfiguration.class, GarageConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class ReviewPhotosTests {

	private static final String LENS = "stade-bollaert-delelis";

	private static final byte[] LANDSCAPE = JpegSamples.withPosition(JpegSamples.jpeg(800, 600));

	private static final byte[] PORTRAIT = JpegSamples.jpeg(300, 500);

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ReviewModeration moderation;

	@Autowired
	ReviewErasure erasure;

	@Autowired
	ReviewPhotos photos;

	@MockitoSpyBean
	PhotoStore store;

	ReviewSamples samples;

	UUID author;

	UUID lens;

	@BeforeEach
	void createAuthor() {
		samples = new ReviewSamples(jdbc);
		samples.clear();
		author = samples.account();
		lens = samples.stadiumId(LENS);
	}

	@AfterEach
	void removeReviews() {
		samples.clear();
	}

	@Test
	void publishesAReviewWithItsPhotos(CapturedOutput output) throws Exception {
		UUID id = UUID.randomUUID();

		MvcTestResult created = send(id, "[{\"description\":\"Tribune reconnaissable\"},{\"decorative\":true}]",
				LANDSCAPE, PORTRAIT);

		assertThat(created).hasStatus(HttpStatus.CREATED);
		MvcTestResult list = mvc.get().uri("/api/stadiums/{id}/reviews", lens).exchange();
		for (MvcTestResult result : List.of(created, list)) {
			String path = result == created ? "$" : "$.reviews[0]";
			assertThat(this.<List<String>>read(result, path + ".photos[*].description"))
				.containsExactly("Tribune reconnaissable", null);
			assertThat(this.<List<Integer>>read(result, path + ".photos[*].width")).containsExactly(800, 300);
			assertThat(this.<List<Integer>>read(result, path + ".photos[*].height")).containsExactly(600, 500);
		}
		HttpResponse<byte[]> thumbnail = fetch(read(list, "$.reviews[0].photos[0].thumbnail"));
		assertThat(thumbnail.statusCode()).isEqualTo(200);
		assertThat(new String(thumbnail.body(), StandardCharsets.ISO_8859_1)).startsWith("RIFF").doesNotContain("Exif");
		assertThat(output.getAll()).contains(id.toString()).doesNotContain("Tribune reconnaissable", "X-Amz-Signature");
	}

	@Test
	void leadsToTheWholePhoto() throws Exception {
		UUID id = UUID.randomUUID();
		String photo = read(send(id, "[{\"decorative\":true}]", LANDSCAPE), "$.photos[0].id");
		String address = "/api/stadiums/%s/reviews/%s/photos/%s";

		MvcTestResult found = mvc.get().uri(address.formatted(lens, id, photo)).exchange();

		assertThat(found).hasStatus(HttpStatus.FOUND);
		assertThat(fetch(found.getResponse().getHeader("Location")).statusCode()).isEqualTo(200);
		UUID other = samples.on(LENS).save();
		for (String wrong : List.of(address.formatted(samples.stadiumId("san-siro"), id, photo),
				address.formatted(lens, other, photo), address.formatted(lens, id, UUID.randomUUID()))) {
			assertThat(mvc.get().uri(wrong)).hasStatus(HttpStatus.NOT_FOUND);
		}
	}

	@Test
	void hidesThePhotosOfAHiddenReview() {
		UUID id = UUID.randomUUID();
		String photo = read(send(id, "[{\"description\":\"Tribune\"}]", LANDSCAPE), "$.photos[0].id");
		jdbc.sql("""
				INSERT INTO report (id, review_id, reason, status, created_at)
				VALUES (gen_random_uuid(), :review, 'FAKE', 'PENDING', now())
				""").param("review", id).update();
		moderation.hide(id);

		assertThat(mvc.get().uri("/api/stadiums/{s}/reviews/{r}/photos/{p}", lens, id, photo))
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(moderate("/api/moderation/reviews/" + id)).bodyJson()
			.isLenientlyEqualTo("{\"review\":{\"hidden\":true,\"photos\":[{\"description\":\"Tribune\"}]}}");
		assertThat(moderate("/api/moderation/reviews/" + id + "/photos/" + photo)).hasStatus(HttpStatus.FOUND);
		assertThat(moderate("/api/moderation/reviews/" + id + "/photos/" + UUID.randomUUID()))
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.get()
			.uri("/api/moderation/reviews/{r}/photos/{p}", id, photo)
			.with(user(author.toString()).roles("MEMBER"))).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void refusesAFakeImage() {
		byte[] fake = "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8);

		assertThat(send(UUID.randomUUID(), "[{\"decorative\":true},{\"decorative\":true}]", PORTRAIT, fake))
			.hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.isLenientlyEqualTo("{\"errors\":[{\"field\":\"photos.1\",\"code\":\"invalid\"}]}");

		assertThat(jdbc.sql("SELECT count(*) FROM review").query(Integer.class).single()).isZero();
		verify(store).discard(argThat(keys -> keys.size() == 1));
	}

	@Test
	void refusesFilesThatDoNotMatchTheirDescriptions() {
		for (MvcTestResult result : List.of(send(UUID.randomUUID(), "[{\"decorative\":true}]", PORTRAIT, PORTRAIT),
				send(UUID.randomUUID(), "[{\"decorative\":true}]"), send(UUID.randomUUID(), "[]", PORTRAIT))) {
			assertThat(result).hasStatus(HttpStatus.BAD_REQUEST)
				.bodyJson()
				.isLenientlyEqualTo("{\"errors\":[{\"field\":\"photos\",\"code\":\"mismatch\"}]}");
		}
		verify(store, never()).store(any());
	}

	@Test
	void keepsOneSetOfPhotosWhenTheReviewIsSentAgain() {
		UUID id = UUID.randomUUID();
		String captions = "[{\"decorative\":true}]";
		String first = read(send(id, captions, PORTRAIT), "$.photos[0].id");

		MvcTestResult again = send(id, captions, PORTRAIT);

		assertThat(again).hasStatusOk();
		assertThat(this.<List<String>>read(again, "$.photos[*].id")).containsExactly(first);
		verify(store, times(1)).store(any());
	}

	@Test
	void discardsThePhotosOfAnErasedReview() throws Exception {
		UUID id = UUID.randomUUID();
		MvcTestResult created = send(id, "[{\"decorative\":true}]", PORTRAIT);
		UUID key = UUID.fromString(read(created, "$.photos[0].id"));
		String thumbnail = read(created, "$.photos[0].thumbnail");
		assertThat(photos.used(List.of(key, UUID.randomUUID()))).containsExactly(key);

		erasure.eraseReviewsOf(author);

		assertThat(photos.used(List.of(key))).isEmpty();
		for (int attempt = 0; attempt < 50 && fetch(thumbnail).statusCode() != 404; attempt++) {
			Thread.sleep(100);
		}
		assertThat(fetch(thumbnail).statusCode()).isEqualTo(404);
	}

	@Test
	void readsAFewSubmissionsAtOnce() throws Exception {
		CountDownLatch reading = new CountDownLatch(4);
		CountDownLatch released = new CountDownLatch(1);
		doAnswer(call -> {
			reading.countDown();
			released.await(20, SECONDS);
			return call.callRealMethod();
		}).when(store).store(any());
		String captions = "[{\"decorative\":true}]";
		try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
			List<Future<Integer>> sent = new ArrayList<>();
			for (int day = 10; day < 14; day++) {
				String visitedOn = "2026-10-" + day;
				sent.add(pool.submit(
						() -> send(UUID.randomUUID(), visitedOn, captions, PORTRAIT).getResponse().getStatus()));
			}
			assertThat(reading.await(10, SECONDS)).isTrue();

			MvcTestResult refused = send(UUID.randomUUID(), captions, PORTRAIT);
			released.countDown();

			assertThat(refused).hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
				.bodyJson()
				.isLenientlyEqualTo("{\"code\":\"photos-unavailable\"}");
			for (Future<Integer> submission : sent) {
				assertThat(submission.get(20, SECONDS)).isEqualTo(201);
			}
		}
		assertThat(send(UUID.randomUUID(), captions, PORTRAIT)).hasStatus(HttpStatus.CREATED);
	}

	@Test
	void requiresASignedInAccount() {
		assertThat(mvc.post()
			.multipart()
			.uri("/api/stadiums/{id}/reviews", lens)
			.file(new MockMultipartFile("photos", PORTRAIT))
			.with(RealCsrfToken.from(mvc))).hasStatus(HttpStatus.FORBIDDEN);
	}

	private MvcTestResult send(UUID id, String captions, byte[]... files) {
		return send(id, "2026-11-09", captions, files);
	}

	private MvcTestResult send(UUID id, String visitedOn, String captions, byte[]... files) {
		String review = """
				{"id":"%s","visitedOn":"%s","costs":{"TICKET":30},"photos":%s,"ratings":{"ATMOSPHERE":5,
				 "CATERING":3,"ACCESS":4,"COMFORT":4,"VALUE_FOR_MONEY":4}}""".formatted(id, visitedOn, captions);
		MockMvcTester.MockMultipartMvcRequestBuilder request = mvc.post()
			.multipart()
			.uri("/api/stadiums/{id}/reviews", lens)
			.with(user(author.toString()).roles("MEMBER"))
			.with(RealCsrfToken.from(mvc));
		request.file(new MockMultipartFile("review", "", MediaType.APPLICATION_JSON_VALUE,
				review.getBytes(StandardCharsets.UTF_8)));
		for (byte[] file : files) {
			request.file(new MockMultipartFile("photos", "photo.jpg", MediaType.IMAGE_JPEG_VALUE, file));
		}
		return request.exchange();
	}

	private MvcTestResult moderate(String address) {
		return mvc.get()
			.uri(address)
			.with(user(samples.account().toString()).authorities(new SimpleGrantedAuthority("ROLE_MODERATOR"),
					FactorGrantedAuthority.fromAuthority(FactorGrantedAuthority.PASSWORD_AUTHORITY),
					FactorGrantedAuthority.fromAuthority(FactorGrantedAuthority.OTT_AUTHORITY)))
			.exchange();
	}

	private <V> V read(MvcTestResult result, String path) {
		try {
			return JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), path);
		}
		catch (UnsupportedEncodingException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static HttpResponse<byte[]> fetch(String address) throws IOException, InterruptedException {
		try (HttpClient client = HttpClient.newHttpClient()) {
			return client.send(HttpRequest.newBuilder(URI.create(address)).build(),
					HttpResponse.BodyHandlers.ofByteArray());
		}
	}

}
