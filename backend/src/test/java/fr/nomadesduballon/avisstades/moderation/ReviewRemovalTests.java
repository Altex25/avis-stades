package fr.nomadesduballon.avisstades.moderation;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import fr.nomadesduballon.avisstades.RealCsrfToken;
import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.photos.PhotoStore;
import fr.nomadesduballon.avisstades.reviews.CostType;
import fr.nomadesduballon.avisstades.reviews.Criterion;
import fr.nomadesduballon.avisstades.reviews.ReviewDeleted;
import fr.nomadesduballon.avisstades.reviews.ReviewSamples;

/**
 * Deletion of any review by an administrator, from the request to the database and the e-mails.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@RecordApplicationEvents
@ExtendWith(OutputCaptureExtension.class)
class ReviewRemovalTests {

	private static final String LENS = "stade-bollaert-delelis";

	private static final String EXPLANATION = "Insulte nommément un bénévole.";

	private static final String VALID = "{\"ground\":\"OFFENSIVE\",\"statement\":\"%s\"}".formatted(EXPLANATION);

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ApplicationEvents events;

	@MockitoBean
	JavaMailSender mailSender;

	@MockitoSpyBean
	PhotoStore store;

	ReviewSamples samples;

	UUID karim;

	@BeforeEach
	void createAdministrator() {
		samples = new ReviewSamples(jdbc);
		samples.clear();
		karim = samples.account();
	}

	@AfterEach
	void removeReviews() {
		await().atMost(Duration.ofSeconds(10)).until(() -> count("event_publication") == 0);
		samples.clear();
		jdbc.sql("DELETE FROM user_account WHERE email LIKE '%@removal.example'").update();
	}

	@Test
	void deletesAnyReviewWithItsPhotosAndAverages() {
		UUID review = samples.on(LENS).rated(Criterion.ACCESS, 1).spent(CostType.FOOD, "10").save();
		samples.on(LENS).rated(Criterion.ACCESS, 5).save();
		jdbc.sql("INSERT INTO review_photo VALUES (gen_random_uuid(), :id, 0, NULL, 10, 10)").param("id", review).update();

		assertThat(remove(karim, review, VALID)).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(count("review")).isEqualTo(1);
		assertThat(count("review_photo") + count("review_cost")).isZero();
		assertThat(events.stream(ReviewDeleted.class))
			.containsExactly(new ReviewDeleted(review, samples.stadiumId(LENS)));
		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(mvc.get()
				.uri("/api/stadiums/{id}/statistics", samples.stadiumId(LENS))).bodyJson()
				.isLenientlyEqualTo("{\"reviewCount\":1,\"rating\":5.0}"));
	}

	@Test
	void deletesAReviewHiddenMeanwhile() {
		UUID review = samples.on(LENS).hidden().save();

		assertThat(remove(karim, review, VALID)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(count("review")).isZero();
	}

	@Test
	void keepsATraceWithoutTheExplanation(CapturedOutput output) {
		UUID review = samples.on(LENS).save();
		report(review);

		remove(karim, review, VALID);

		assertThat(mvc.get().uri("/api/moderation/decisions").with(confirmed(samples.account(), "MODERATOR"))).bodyJson()
			.isLenientlyEqualTo("""
					{"decisions":[{"outcome":"DELETED","ground":"OFFENSIVE","stadium":"Stade Bollaert-Delelis","statement":null,
					  "erased":true,"reviewId":null,"moderator":"%s"}]}""".formatted(pseudo(karim)));
		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(count("report") + count("event_publication")).isZero());
		assertThat(output.getAll()).contains("about review " + review + ": DELETED").doesNotContain(EXPLANATION);
	}

	@ParameterizedTest
	@CsvSource(quoteCharacter = '`', textBlock = """
			`{"statement":"Faux"}`,                             ground,    required
			`{"ground":"FAKE"}`,                                statement, required
			`{"ground":"FAKE","statement":"  "}`,               statement, required
			`{"ground":"FAKE","statement":"a\\u0000"}`,         statement, invalid
			""")
	void refusesAMissingGroundOrStatement(String body, String field, String code) {
		UUID review = samples.on(LENS).save();

		assertThat(remove(karim, review, body)).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.isLenientlyEqualTo("{\"errors\":[{\"field\":\"%s\",\"code\":\"%s\"}]}".formatted(field, code));
		assertThat(remove(karim, review, "{\"ground\":\"FAKE\",\"statement\":\"" + "a".repeat(1001) + "\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(count("review")).isEqualTo(1);
		assertThat(count("moderation_decision")).isZero();
	}

	@Test
	void refusesADeletionThroughTheModeration() {
		UUID review = samples.on(LENS).save();
		report(review);

		assertThat(mvc.post()
			.uri("/api/moderation/reviews/{id}/decisions", review)
			.with(confirmed(samples.account(), "MODERATOR"))
			.with(RealCsrfToken.from(mvc))
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"outcome":"DELETED","ground":"FAKE","statement":"Faux","pendingReports":1}""")).hasStatus(
					HttpStatus.BAD_REQUEST)
			.bodyJson()
			.isLenientlyEqualTo("{\"errors\":[{\"field\":\"outcome\",\"code\":\"invalid\"}]}");
		assertThat(count("review")).isEqualTo(1);
	}

	@Test
	void sendsAnAdministratorToTheirOwnReviews() {
		UUID review = samples.on(LENS).by(karim).save();

		assertThat(remove(karim, review, VALID)).hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.isLenientlyEqualTo("{\"code\":\"own-review\"}");
		assertThat(read(karim, review)).bodyJson().isLenientlyEqualTo("{\"own\":true}");
		assertThat(count("review")).isEqualTo(1);
	}

	@Test
	void answersAsUnknownOnceTheAuthorHasDeletedIt() {
		UUID author = samples.account();
		UUID review = samples.on(LENS).by(author).save();
		assertThat(mvc.delete()
			.uri("/api/account/reviews/{id}", review)
			.with(user(author.toString()).roles("MEMBER"))
			.with(RealCsrfToken.from(mvc))).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(remove(karim, review, VALID)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(read(karim, review)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(count("moderation_decision")).isZero();
	}

	@Test
	void deletesOnlyOnce() throws Exception {
		UUID review = samples.on(LENS).by(reachable()).save();
		UUID colleague = samples.account();
		RequestPostProcessor token = RealCsrfToken.from(mvc);
		CyclicBarrier together = new CyclicBarrier(2);
		List<Future<Integer>> attempts = new ArrayList<>();
		try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
			for (UUID administrator : List.of(karim, colleague)) {
				attempts.add(pool.submit(() -> {
					together.await(5, SECONDS);
					return remove(administrator, review, VALID, token).getResponse().getStatus();
				}));
			}
			assertThat(List.of(attempts.get(0).get(20, SECONDS), attempts.get(1).get(20, SECONDS)))
				.containsExactlyInAnyOrder(204, 404);
		}
		assertThat(count("moderation_decision")).isEqualTo(1);
		await().atMost(Duration.ofSeconds(10)).until(() -> count("event_publication") == 0);
		verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
	}

	@Test
	void isReservedToConfirmedAdministrators() {
		UUID review = samples.on(LENS).save();
		RequestPostProcessor admin = user(karim.toString()).roles("ADMIN", "MODERATOR");

		assertThat(mvc.get().uri("/api/admin/reviews/{id}", review)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mvc.get().uri("/api/admin/reviews/{id}", review).with(admin)).hasStatus(HttpStatus.UNAUTHORIZED);
		for (RequestPostProcessor someone : List.of(user(karim.toString()).roles("MEMBER"),
				confirmed(karim, "MODERATOR"))) {
			assertThat(mvc.get().uri("/api/admin/reviews/{id}", review).with(someone)).hasStatus(HttpStatus.FORBIDDEN);
			assertThat(post(review, VALID).with(someone).with(RealCsrfToken.from(mvc))).hasStatus(HttpStatus.FORBIDDEN);
		}
		assertThat(post(review, VALID).with(admin).with(RealCsrfToken.from(mvc))).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(post(review, VALID).with(confirmed(karim, "ADMIN"))).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(count("review")).isEqualTo(1);
	}

	@Test
	void showsAnyReviewToAnAdministrator() {
		UUID review = samples.on(LENS).comment("Nul").from("Lille").hidden().save();
		UUID reporter = report(review);
		report(review);

		MvcTestResult shown = read(karim, review);

		assertThat(shown).hasStatus(HttpStatus.OK).bodyJson().isLenientlyEqualTo("""
				{"review":{"id":"%s","comment":"Nul","hidden":true},"own":false,"pendingReports":2,
				 "stadium":{"slug":"stade-bollaert-delelis","name":"Stade Bollaert-Delelis"}}""".formatted(review));
		assertThat(body(shown)).doesNotContain(reporter.toString(), pseudo(reporter), "Lille");
	}

	@Test
	void writesToEveryoneOnceTheReviewIsGone() {
		UUID author = reachable();
		UUID review = samples.on(LENS).by(author).save();
		UUID reporter = reachable();
		report(review, reporter);

		remove(karim, review, VALID);

		ArgumentCaptor<SimpleMailMessage> messages = ArgumentCaptor.captor();
		verify(mailSender, timeout(10_000).times(2)).send(messages.capture());
		assertThat(messages.getAllValues()).extracting(SimpleMailMessage::getSubject)
			.containsExactlyInAnyOrder("Avis Stades, Les Nomades du Ballon : votre avis a été supprimé",
					"Avis Stades, Les Nomades du Ballon : votre signalement a été traité");
		assertThat(messages.getAllValues()).filteredOn(message -> message.getSubject().contains("signalement"))
			.singleElement()
			.satisfies(message -> assertThat(message.getText()).contains("a décidé de le supprimer")
				.doesNotContain(EXPLANATION));
	}

	@Test
	void saysThatADeletionFollowsAReportEvenOnceHandledOrWithoutItsAuthor() {
		UUID hidden = samples.on(LENS).by(reachable()).hidden().save();
		UUID reported = samples.on(LENS).by(reachable()).save();
		report(reported);
		jdbc.sql("UPDATE report SET reporter_id = NULL").update();

		remove(karim, hidden, VALID);
		remove(karim, reported, VALID);

		ArgumentCaptor<SimpleMailMessage> messages = ArgumentCaptor.captor();
		verify(mailSender, timeout(10_000).times(2)).send(messages.capture());
		assertThat(messages.getAllValues())
			.allSatisfy(message -> assertThat(message.getText()).contains("à la suite d'un signalement"));
	}

	@Test
	void neverStoresTheExplanationWithThoseWhoReported() {
		UUID reporter = reachable();
		UUID review = samples.on(LENS).by(reachable()).save();
		report(review, reporter);
		doThrow(new MailSendException("Down")).when(mailSender).send(any(SimpleMailMessage.class));

		remove(karim, review, VALID);

		verify(mailSender, timeout(10_000).times(2)).send(any(SimpleMailMessage.class));
		assertThat(jdbc.sql("SELECT serialized_event FROM event_publication").query(String.class).list())
			.noneMatch(event -> event.contains("bénévole") && event.contains(reporter.toString()));
		jdbc.sql("DELETE FROM event_publication").update();
	}

	@Test
	void showsThePhotosOfAnyReviewToAdministratorsOnly() {
		UUID review = samples.on(LENS).hidden().save();
		UUID other = samples.on(LENS).save();
		UUID photo = UUID.randomUUID();
		jdbc.sql("INSERT INTO review_photo VALUES (:photo, :id, 0, NULL, 10, 10)")
			.param("photo", photo)
			.param("id", review)
			.update();
		doReturn(Optional.of(URI.create("https://photos.example/" + photo))).when(store).full(photo);

		assertThat(photo(review, photo).with(confirmed(karim, "ADMIN"))).hasStatus(HttpStatus.FOUND);
		assertThat(photo(other, photo).with(confirmed(karim, "ADMIN"))).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(photo(review, photo).with(confirmed(karim, "MODERATOR"))).hasStatus(HttpStatus.FORBIDDEN);
	}

	private MockMvcTester.MockMvcRequestBuilder photo(UUID review, UUID photo) {
		return mvc.get().uri("/api/admin/reviews/{review}/photos/{photo}", review, photo);
	}

	@Test
	void sendsNothingToADemonstrationAccount() {
		UUID review = samples.on(LENS).save();

		assertThat(remove(karim, review, VALID)).hasStatus(HttpStatus.NO_CONTENT);

		await().atMost(Duration.ofSeconds(10)).until(() -> count("event_publication") == 0);
		verify(mailSender, never()).send(any(SimpleMailMessage.class));
	}

	private UUID reachable() {
		UUID account = samples.account();
		jdbc.sql("UPDATE user_account SET email = :email WHERE id = :id")
			.param("email", account + "@removal.example")
			.param("id", account)
			.update();
		return account;
	}

	private MvcTestResult remove(UUID administrator, UUID review, String body) {
		return remove(administrator, review, body, RealCsrfToken.from(mvc));
	}

	private MvcTestResult remove(UUID administrator, UUID review, String body, RequestPostProcessor token) {
		return post(review, body).with(confirmed(administrator, "ADMIN")).with(token).exchange();
	}

	private MockMvcTester.MockMvcRequestBuilder post(UUID review, String body) {
		return mvc.post()
			.uri("/api/admin/reviews/{id}/deletion", review)
			.contentType(MediaType.APPLICATION_JSON)
			.content(body);
	}

	private MvcTestResult read(UUID administrator, UUID review) {
		return mvc.get().uri("/api/admin/reviews/{id}", review).with(confirmed(administrator, "ADMIN")).exchange();
	}

	private static RequestPostProcessor confirmed(UUID account, String role) {
		List<GrantedAuthority> authorities = new ArrayList<>(List.of(new SimpleGrantedAuthority("ROLE_" + role),
				FactorGrantedAuthority.fromAuthority(FactorGrantedAuthority.PASSWORD_AUTHORITY),
				FactorGrantedAuthority.fromAuthority(FactorGrantedAuthority.OTT_AUTHORITY)));
		if ("ADMIN".equals(role)) {
			authorities.add(new SimpleGrantedAuthority("ROLE_MODERATOR"));
		}
		return user(account.toString()).authorities(authorities);
	}

	private UUID report(UUID review) {
		return report(review, samples.account());
	}

	private UUID report(UUID review, UUID reporter) {
		jdbc.sql("""
				INSERT INTO report (id, review_id, reporter_id, reason, status, created_at)
				VALUES (gen_random_uuid(), :review, :reporter, 'OFFENSIVE', 'PENDING', now())
				""").param("review", review).param("reporter", reporter).update();
		return reporter;
	}

	private int count(String table) {
		return jdbc.sql("SELECT count(*) FROM " + table).query(Integer.class).single();
	}

	private String pseudo(UUID account) {
		return jdbc.sql("SELECT pseudo FROM user_account WHERE id = :id").param("id", account).query(String.class).single();
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		}
		catch (UnsupportedEncodingException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
