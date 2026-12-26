package fr.nomadesduballon.avisstades.stadiums;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.annotation.Transactional;

import fr.nomadesduballon.avisstades.TestcontainersConfiguration;

/**
 * Search and pages of the real catalogue. Expectations name known stadiums, never the size of the catalogue.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class StadiumControllerTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Test
	void listsTheWholeCatalogueWithoutAuthentication() {
		assertThat(slugs(mvc.get().uri("/api/stadiums").exchange())).hasSize(stadiumCount())
			.isSorted()
			.contains("stade-bollaert-delelis", "san-siro");
		assertThat(slugs(search(" "))).hasSize(stadiumCount());
	}

	@ParameterizedTest
	@CsvSource(quoteCharacter = '"', textBlock = """
			lens bollaert,       stade-bollaert-delelis
			VILLENEUVE D'ASCQ,   stade-pierre-mauroy
			lille,               stade-pierre-mauroy
			munchen,             allianz-arena
			inter meazza,        san-siro
			psg,                 parc-des-princes
			valenciennes,        stade-du-hainaut
			madrid,              metropolitano santiago-bernabeu vallecas
			asse,                stade-geoffroy-guichard
			nancy,               stade-marcel-picot
			red star,            stade-bauer
			""")
	void findsStadiums(String typed, String expected) {
		assertThat(slugs(search(typed))).contains(expected.split(" ")).hasSizeLessThan(stadiumCount());
	}

	@Test
	void ignoresRepeatedWords() {
		assertThat(slugs(search("lens ".repeat(20)))).isEqualTo(slugs(search("lens")));
	}

	@Test
	void doesNotConfuseAStadiumWithTheOneItReplacesForAWhile() {
		assertThat(slugs(search("villamarin"))).isEmpty();
		assertThat(slugs(search("betis"))).contains("la-cartuja");
	}

	@Test
	void matchesTheStartOfWordsOnly() {
		assertThat(slugs(search("om"))).contains("stade-velodrome").doesNotContain("stadio-olimpico");
	}

	@Test
	void findsTheStadiumsOfACountry() {
		int italian = jdbc.sql("SELECT count(*) FROM stadium WHERE country = 'IT'").query(Integer.class).single();

		assertThat(search("italie")).bodyJson()
			.extractingPath("$[*].country")
			.asArray()
			.hasSize(italian)
			.containsOnly("Italie");
	}

	@ParameterizedTest
	@ValueSource(strings = { "lens lille", "drome", "xyz" })
	void returnsNothingWhenAWordDoesNotMatch(String typed) {
		assertThat(slugs(search(typed))).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "%%", "_", "'; DROP TABLE stadium; --", "\\", "\u0000" })
	void treatsSpecialCharactersAsText(String typed) {
		int before = stadiumCount();

		assertThat(slugs(search(typed))).isEmpty();
		assertThat(stadiumCount()).isEqualTo(before);
	}

	@Test
	void refusesATooLongSearch() {
		assertThat(search("a".repeat(101))).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.detail")
			.isEqualTo("Invalid request");
		assertThat(search("a".repeat(100))).hasStatusOk();
	}

	@Test
	void showsBothClubsOfASharedStadium() {
		assertThat(stadium("san-siro")).hasStatusOk()
			.bodyJson()
			.extractingPath("$.clubs")
			.asArray()
			.contains("AC Milan", "Inter Milan");
	}

	@Test
	@Transactional
	void listsAStadiumWithoutClub() {
		jdbc.sql("""
				INSERT INTO stadium (slug, name, city, country) VALUES ('stade-sans-club', 'Stade Sans Club', 'Lens', 'FR')
				""").update();

		assertThat(search("sans club")).bodyJson().extractingPath("$[0].clubs").asArray().isEmpty();
		assertThat(stadium("stade-sans-club")).hasStatusOk().bodyJson().extractingPath("$.capacity").isNull();
	}

	@Test
	void showsAStadium() {
		assertThat(stadium("stade-bollaert-delelis")).hasStatusOk().bodyJson().isLenientlyEqualTo("""
				{
				  "slug": "stade-bollaert-delelis",
				  "name": "Stade Bollaert-Delelis",
				  "city": "Lens",
				  "country": "France",
				  "clubs": ["RC Lens"],
				  "capacity": 38223
				}
				""");
	}

	@Test
	void answersNotFoundForAnUnknownStadium() {
		assertThat(stadium("inconnu")).hasStatus(HttpStatus.NOT_FOUND)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("stadium-not-found");
	}

	@Test
	void refusesWritesOnTheCatalogue() {
		assertThat(mvc.post().uri("/api/stadiums")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mvc.delete().uri("/api/stadiums/san-siro")).hasStatus(HttpStatus.FORBIDDEN);
	}

	private MvcTestResult search(String typed) {
		return mvc.get().uri("/api/stadiums").queryParam("q", typed).exchange();
	}

	private MvcTestResult stadium(String slug) {
		return mvc.get().uri("/api/stadiums/{slug}", slug).exchange();
	}

	private static List<String> slugs(MvcTestResult result) {
		assertThat(result).hasStatusOk();
		return JsonPath.read(new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8),
				"$[*].slug");
	}

	private int stadiumCount() {
		return jdbc.sql("SELECT count(*) FROM stadium").query(Integer.class).single();
	}

}
