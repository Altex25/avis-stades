package fr.nomadesduballon.avisstades.reviews;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import fr.nomadesduballon.avisstades.TestcontainersConfiguration;

/**
 * Fictitious reviews: where they are loaded, and what they contain.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class DemoReviewsTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	DataSource dataSource;

	@Autowired
	Flyway flyway;

	ReviewSamples samples;

	@BeforeEach
	@AfterEach
	void removeReviews() {
		samples = new ReviewSamples(jdbc);
		samples.clear();
		jdbc.sql("DELETE FROM user_account WHERE email LIKE 'demo-_@demo.invalid'").update();
	}

	@Test
	void isNotLoadedByDefault() {
		assertThat(Arrays.stream(flyway.getConfiguration().getLocations()).map(Object::toString)).isNotEmpty()
			.noneMatch(location -> location.contains("demo"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "recette", "local" })
	void isLoadedInRecetteAndLocally(String profile) throws IOException {
		assertThat(PropertiesLoaderUtils
			.loadProperties(new ClassPathResource("application-" + profile + ".properties"))
			.getProperty("spring.flyway.locations")).isEqualTo("classpath:db/migration,classpath:db/demo");
	}

	@Test
	void isNamedByNoOtherConfiguration() throws IOException {
		List<String> withDemo = new ArrayList<>();
		for (Resource configuration : new PathMatchingResourcePatternResolver()
			.getResources("classpath*:application*.*")) {
			if (configuration.getContentAsString(StandardCharsets.UTF_8).contains("db/demo")) {
				withDemo.add(configuration.getFilename());
			}
		}

		assertThat(withDemo).containsExactlyInAnyOrder("application-recette.properties",
				"application-local.properties");
	}

	@Test
	void canBeReplayed() {
		UUID real = samples.on("stade-bollaert-delelis").save();

		load();
		load();

		assertThat(published("stade-bollaert-delelis")).isEqualTo(12);
		assertThat(published("stade-pierre-mauroy")).isEqualTo(5);
		assertThat(published("parc-des-princes")).isEqualTo(4);
		assertThat(published("stade-velodrome")).isEqualTo(2);
		assertThat(published("stade-du-hainaut")).isEqualTo(2);
		assertThat(published("san-siro")).isZero();
		assertThat(count("FROM review WHERE demo AND status = 'HIDDEN'")).isEqualTo(1);
		assertThat(count("FROM review r JOIN user_account a ON a.id = r.author_id WHERE r.demo")).isEqualTo(26);
		assertThat(count("FROM review WHERE id = '" + real + "' AND NOT demo")).isEqualTo(1);
		String lens = "JOIN review r ON r.id = review_id JOIN stadium s ON s.id = r.stadium_id "
				+ "WHERE r.demo AND r.status = 'PUBLISHED' AND s.slug = 'stade-bollaert-delelis'";
		assertThat(count("FROM review_rating " + lens + " AND criterion = 'REDUCED_MOBILITY'")).isEqualTo(9);
		assertThat(count("FROM (SELECT DISTINCT review_id FROM review_cost " + lens + ") AS priced")).isEqualTo(10);
	}

	@Test
	void givesTheTransportOfMostReviews() {
		load();

		assertThat(count("FROM review WHERE demo AND transport_mode IS NOT NULL")).isBetween(21, 25);
	}

	@Test
	void startsEvenIfAPseudoIsTaken() {
		load();
		samples.clear();
		jdbc.sql("UPDATE user_account SET id = gen_random_uuid(), email = 'demo-9@demo.invalid' WHERE pseudo = 'Demo-Virage'")
			.update();

		load();

		assertThat(count("FROM review WHERE demo")).isEqualTo(26);
	}

	@Test
	void cannotSignIn() {
		load();
		assertThat(count("FROM user_account WHERE email LIKE 'demo-_@demo.invalid' AND password_hash = '{bcrypt}!'"))
			.isEqualTo(4);

		MvcTestResult demo = signIn("demo-1@demo.invalid");
		MvcTestResult unknown = signIn("personne@demo.invalid");

		assertThat(demo).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(unknown).hasStatus(HttpStatus.UNAUTHORIZED);
	}

	private void load() {
		new ResourceDatabasePopulator(new ClassPathResource("db/demo/R__demo_reviews.sql")).execute(dataSource);
	}

	private int published(String slug) {
		return count("FROM review r JOIN stadium s ON s.id = r.stadium_id WHERE r.demo AND r.status = 'PUBLISHED' "
				+ "AND s.slug = '" + slug + "'");
	}

	private int count(String from) {
		return jdbc.sql("SELECT count(*) " + from).query(Integer.class).single();
	}

	private MvcTestResult signIn(String email) {
		var csrf = mvc.get().uri("/api/session").exchange().getResponse().getCookie("XSRF-TOKEN");
		return mvc.post()
			.uri("/api/session")
			.cookie(csrf)
			.header("X-XSRF-TOKEN", csrf.getValue())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"un mot de passe quelconque\"}".formatted(email))
			.exchange();
	}

}
