package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.util.UriComponentsBuilder;

import fr.nomadesduballon.avisstades.MutableClock;
import fr.nomadesduballon.avisstades.TestcontainersConfiguration;

@Import({ TestcontainersConfiguration.class, AccountRegistrationTests.Clocks.class })
@SpringBootTest
@AutoConfigureMockMvc
@RecordApplicationEvents
class AccountRegistrationTests {

	private static final AtomicInteger SEQUENCE = new AtomicInteger();

	private static final String STRONG_PASSWORD = "Tribune-Nord7";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	AccountRepository accounts;

	@Autowired
	PseudoReservationRepository reservations;

	@Autowired
	AccountRegistration registration;

	@Autowired
	MutableClock clock;

	@Autowired
	ApplicationEvents events;

	@MockitoBean
	JavaMailSender mailSender;

	private final int test = SEQUENCE.incrementAndGet();

	private final String client = "10.0.0." + test;

	private final String julien = "julien" + test + "@example.org";

	private final String pseudo = "Julien" + test;

	@AfterEach
	void deleteAccounts() {
		accounts.deleteAll();
		reservations.deleteAll();
	}

	@Test
	void createsAnUnverifiedAccountAndRequestsItsVerificationEmail() {
		assertThat(register(pseudo, julien.toUpperCase(), STRONG_PASSWORD)).hasStatus(HttpStatus.ACCEPTED);

		Account account = accounts.findByNormalizedEmail(julien).orElseThrow();
		assertThat(account.getStatus()).isEqualTo(AccountStatus.UNVERIFIED);
		assertThat(account.getEmail()).isEqualTo(julien);
		assertThat(account.getPasswordHash()).startsWith("{bcrypt}").doesNotContain(STRONG_PASSWORD);
		assertThat(account.getTermsVersion()).isEqualTo(AccountRegistration.TERMS_VERSION);
		assertThat(events.stream(VerificationEmailRequested.class)).singleElement()
			.satisfies(event -> assertThat(event.verificationLink())
				.startsWith("http://localhost:8080/avis-stades/verification?jeton="));
	}

	@Test
	void verifiesTheAccountWithAValidLink() {
		register(pseudo, julien, STRONG_PASSWORD);

		assertThat(verify(lastToken())).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(accounts.findByNormalizedEmail(julien).orElseThrow().getStatus()).isEqualTo(AccountStatus.VERIFIED);
	}

	@Test
	void refusesAnExpiredLink() {
		register(pseudo, julien, STRONG_PASSWORD);
		clock.advance(AccountRegistration.LINK_VALIDITY.plusSeconds(1));

		assertThat(verify(lastToken())).hasStatus(HttpStatus.GONE);
		assertThat(accounts.findByNormalizedEmail(julien).orElseThrow().getStatus())
			.isEqualTo(AccountStatus.UNVERIFIED);
	}

	@Test
	void refusesALinkAlreadyUsedOrUnknown() {
		register(pseudo, julien, STRONG_PASSWORD);
		String token = lastToken();
		verify(token);

		assertThat(verify(token)).hasStatus(HttpStatus.GONE);
		assertThat(verify("unknown-token")).hasStatus(HttpStatus.GONE);
	}

	@Test
	void answersAVerifiedEmailLikeANewOneAndInformsItsOwner() {
		register(pseudo, julien, STRONG_PASSWORD);
		verify(lastToken());

		assertThat(register("Autre" + test, julien.toUpperCase(), "Autre-Tribune9")).hasStatus(HttpStatus.ACCEPTED)
			.body()
			.isEmpty();

		assertThat(accounts.count()).isEqualTo(1);
		assertThat(events.stream(RegistrationAttemptedWithExistingEmail.class)).singleElement()
			.isEqualTo(new RegistrationAttemptedWithExistingEmail(pseudo, julien));
	}

	@Test
	void doesNotRevealThroughThePseudoWhetherAnAddressHasAnAccount() {
		register(pseudo, julien, STRONG_PASSWORD);
		verify(lastToken());

		register("Sonde" + test, julien, STRONG_PASSWORD);
		register("Sonde2" + test, "nouveau" + test + "@example.org", STRONG_PASSWORD);

		assertThat(register("Sonde" + test, "autre" + test + "@example.org", STRONG_PASSWORD))
			.hasStatus(HttpStatus.CONFLICT);
		assertThat(register("Sonde2" + test, "autre2" + test + "@example.org", STRONG_PASSWORD))
			.hasStatus(HttpStatus.CONFLICT);
	}

	@Test
	void restartsAnUnverifiedRegistrationSoThatOnlyTheOwnerOfTheAddressSetsThePassword() {
		register("Intrus" + test, julien, "Mot-De-Passe-Intrus1");
		String intruderToken = lastToken();

		assertThat(register(pseudo, julien, STRONG_PASSWORD)).hasStatus(HttpStatus.ACCEPTED);

		Account account = accounts.findByNormalizedEmail(julien).orElseThrow();
		assertThat(account.getPseudo()).isEqualTo(pseudo);
		assertThat(verify(intruderToken)).hasStatus(HttpStatus.GONE);
		assertThat(verify(lastToken())).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(events.stream(RegistrationAttemptedWithExistingEmail.class)).isEmpty();
	}

	@Test
	void refusesAWeakPasswordOnItsField() {
		assertThat(register(pseudo, julien, "motdepasse")).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.errors[0].field", value -> assertThat(value).isEqualTo("password"))
			.hasPathSatisfying("$.errors[0].code", value -> assertThat(value).isEqualTo("weak"));
		assertThat(accounts.count()).isZero();
	}

	@Test
	void refusesAPasswordLongerThanBcryptAcceptsWithoutAnError500() {
		String passphrase = "Une très longue phrase de passe accentuée, écrite à l'été près du stade Félix-Bollaert";

		assertThat(register(pseudo, julien, passphrase)).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.errors[0].code", value -> assertThat(value).isEqualTo("too-long"));
	}

	@Test
	void refusesInvalidFieldsAndUnacceptedTerms() {
		assertThat(register("J", "not-an-email", STRONG_PASSWORD, false)).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.errors[*].field")
			.asArray()
			.containsExactlyInAnyOrder("pseudo", "email", "termsAccepted");
	}

	@Test
	void refusesAPseudoThatIsAlreadyTaken() {
		register(pseudo, julien, STRONG_PASSWORD);

		assertThat(register(pseudo.toUpperCase(), "autre" + test + "@example.org", STRONG_PASSWORD))
			.hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.hasPathSatisfying("$.errors[0].field", value -> assertThat(value).isEqualTo("pseudo"))
			.hasPathSatisfying("$.errors[0].code", value -> assertThat(value).isEqualTo("taken"));
	}

	@Test
	void sendsANewLinkThatReplacesThePreviousOne() {
		register(pseudo, julien, STRONG_PASSWORD);
		String firstToken = lastToken();

		assertThat(post("/api/accounts/verification-links", "{\"email\":\"%s\"}".formatted(julien)))
			.hasStatus(HttpStatus.ACCEPTED);

		assertThat(events.stream(VerificationEmailRequested.class)).hasSize(2);
		assertThat(verify(firstToken)).hasStatus(HttpStatus.GONE);
		assertThat(verify(lastToken())).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void answersANewLinkRequestTheSameWayForAnUnknownAddress() {
		assertThat(post("/api/accounts/verification-links", "{\"email\":\"inconnu" + test + "@example.org\"}"))
			.hasStatus(HttpStatus.ACCEPTED);
		assertThat(events.stream(VerificationEmailRequested.class)).isEmpty();
	}

	@Test
	void sendsAtMostThreeEmailsADayToTheSameAddress() {
		register(pseudo, julien, STRONG_PASSWORD);
		for (int attempt = 0; attempt < 3; attempt++) {
			assertThat(post("/api/accounts/verification-links", "{\"email\":\"%s\"}".formatted(julien)))
				.hasStatus(HttpStatus.ACCEPTED);
		}

		assertThat(events.stream(VerificationEmailRequested.class))
			.hasSize(AccountRegistration.EMAILS_PER_RECIPIENT_PER_DAY);
	}

	@Test
	void keepsTheLastLinkUsableOnceTheDailyLimitIsReached() {
		register(pseudo, julien, STRONG_PASSWORD);
		requestNewLink();
		requestNewLink();
		String received = lastToken();

		assertThat(requestNewLink()).hasStatus(HttpStatus.ACCEPTED);
		assertThat(register("Intrus" + test, julien, "Mot-De-Passe-Intrus1")).hasStatus(HttpStatus.ACCEPTED);

		assertThat(accounts.findByNormalizedEmail(julien).orElseThrow().getPseudo()).isEqualTo(pseudo);
		assertThat(verify(received)).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void letsTheOwnerTryTheSamePseudoAgainTheDayAfterTheLimit() {
		register(pseudo, julien, STRONG_PASSWORD);
		requestNewLink();
		requestNewLink();
		register("Nouveau" + test, julien, STRONG_PASSWORD);

		clock.advance(Duration.ofDays(1));
		assertThat(register("Nouveau" + test, julien, STRONG_PASSWORD)).hasStatus(HttpStatus.ACCEPTED);
		assertThat(accounts.findByNormalizedEmail(julien).orElseThrow().getPseudo()).isEqualTo("Nouveau" + test);
	}

	@Test
	void doesNotConfirmAnAddressWithThePasswordOfSomeoneElse() {
		register(pseudo, julien, STRONG_PASSWORD);
		register("Intrus" + test, julien, "Mot-De-Passe-Intrus1");

		assertThat(verify(lastToken(), STRONG_PASSWORD)).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.errors[0]")
			.asMap()
			.containsEntry("field", "password")
			.containsEntry("code", "wrong");
		assertThat(accounts.findByNormalizedEmail(julien).orElseThrow().isVerified()).isFalse();

		register(pseudo, julien, STRONG_PASSWORD);
		assertThat(verify(lastToken(), STRONG_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void limitsThePasswordsTriedOnALink() {
		register(pseudo, julien, STRONG_PASSWORD);
		String token = lastToken();
		for (int attempt = 0; attempt < AccountRegistration.CONFIRMATIONS_PER_ACCOUNT_PER_HOUR; attempt++) {
			assertThat(verify(token, "Mauvais-Passe" + attempt)).hasStatus(HttpStatus.BAD_REQUEST);
		}

		assertThat(verify(token, STRONG_PASSWORD)).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
		clock.advance(Duration.ofHours(1));
		assertThat(verify(token, STRONG_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void limitsRequestsFromTheSameClient() {
		for (int attempt = 0; attempt < AccountController.REQUESTS_PER_CLIENT_PER_HOUR; attempt++) {
			assertThat(register(pseudo + "x" + attempt, attempt + julien, STRONG_PASSWORD))
				.hasStatus(HttpStatus.ACCEPTED);
		}

		assertThat(register(pseudo + "y", "y" + julien, STRONG_PASSWORD)).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
	}

	@Test
	void refusesARegistrationWithoutCsrfToken() {
		assertThat(mvc.post()
			.uri("/api/accounts")
			.contentType(MediaType.APPLICATION_JSON)
			.content(registration(pseudo, julien, STRONG_PASSWORD, true))).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(accounts.count()).isZero();
	}

	@Test
	void purgesUnconfirmedRegistrationsAfterSevenDays() {
		register(pseudo, julien, STRONG_PASSWORD);
		register("Confirme" + test, "confirme" + test + "@example.org", STRONG_PASSWORD);
		verify(lastToken());

		clock.advance(AccountRegistration.UNVERIFIED_RETENTION.plus(Duration.ofMinutes(1)));
		registration.purge();

		assertThat(accounts.findByNormalizedEmail(julien)).isEmpty();
		assertThat(accounts.findByNormalizedEmail("confirme" + test + "@example.org")).isPresent();
	}

	private MvcTestResult register(String pseudo, String email, String password) {
		return register(pseudo, email, password, true);
	}

	private MvcTestResult register(String pseudo, String email, String password, boolean termsAccepted) {
		return post("/api/accounts", registration(pseudo, email, password, termsAccepted));
	}

	private static String registration(String pseudo, String email, String password, boolean termsAccepted) {
		return """
				{"pseudo":"%s","email":"%s","password":"%s","termsAccepted":%s}
				""".formatted(pseudo, email, password, termsAccepted);
	}

	private MvcTestResult verify(String token) {
		return verify(token, STRONG_PASSWORD);
	}

	private MvcTestResult verify(String token, String password) {
		return post("/api/accounts/verifications",
				"{\"token\":\"%s\",\"password\":\"%s\"}".formatted(token, password));
	}

	private MvcTestResult requestNewLink() {
		return post("/api/accounts/verification-links", "{\"email\":\"%s\"}".formatted(julien));
	}

	private MvcTestResult post(String uri, String json) {
		Cookie csrf = mvc.get().uri("/").exchange().getResponse().getCookie("XSRF-TOKEN");
		return mvc.post()
			.uri(uri)
			.with(request -> {
				request.setRemoteAddr(client);
				return request;
			})
			.cookie(csrf)
			.header("X-XSRF-TOKEN", csrf.getValue())
			.contentType(MediaType.APPLICATION_JSON)
			.content(json)
			.exchange();
	}

	private String lastToken() {
		String link = events.stream(VerificationEmailRequested.class)
			.reduce((first, second) -> second)
			.orElseThrow()
			.verificationLink();
		return UriComponentsBuilder.fromUriString(link).build().getQueryParams().getFirst("jeton");
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class Clocks {

		@Bean
		@Primary
		MutableClock mutableClock() {
			return new MutableClock(Instant.parse("2026-12-07T10:00:00Z"));
		}

	}

}
