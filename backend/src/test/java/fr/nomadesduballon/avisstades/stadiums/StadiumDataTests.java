package fr.nomadesduballon.avisstades.stadiums;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import fr.nomadesduballon.avisstades.TestcontainersConfiguration;

/**
 * Rules that the catalogue delivered by the migrations must keep as it grows; no test depends on its size.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class StadiumDataTests {

	private static final Map<String, Bounds> BOUNDS = Map.of("France", new Bounds(41, 51.5, -5.5, 10), "Monaco",
			new Bounds(43.7, 43.8, 7.3, 7.5), "Espagne", new Bounds(35, 44, -10, 5), "Allemagne",
			new Bounds(47, 55.5, 5.5, 15.5), "Angleterre", new Bounds(49.5, 56, -6.5, 2), "Italie",
			new Bounds(36, 47.5, 6.5, 19));

	@Autowired
	JdbcClient jdbc;

	@Test
	void referencesStadiumsInEachCountry() {
		List<String> empty = jdbc.sql("""
				SELECT c.name FROM country c
				WHERE NOT EXISTS (SELECT 1 FROM stadium s WHERE s.country = c.code)
				""").query(String.class).list();

		assertThat(jdbc.sql("SELECT name FROM country").query(String.class).list()).containsAll(BOUNDS.keySet());
		assertThat(empty).isEmpty();
	}

	@Test
	void givesSeveralClubsToTheSharedStadiums() {
		List<String> shared = jdbc.sql("""
				SELECT s.slug FROM stadium s JOIN club k ON k.stadium_id = s.id
				GROUP BY s.slug HAVING count(*) >= 2
				""").query(String.class).list();

		assertThat(shared).contains("san-siro", "stadio-olimpico");
	}

	@Test
	void knowsTheClubsOfTheSecondFrenchDivision() {
		Map<String, String> stadiums = jdbc.sql("SELECT k.name, s.slug FROM club k JOIN stadium s ON s.id = k.stadium_id")
			.query((row, index) -> Map.entry(row.getString("name"), row.getString("slug")))
			.stream()
			.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

		assertThat(stadiums).containsAllEntriesOf(Map.ofEntries(Map.entry("FC Annecy", "parc-des-sports-annecy"),
				Map.entry("US Boulogne CO", "stade-de-la-liberation"),
				Map.entry("Clermont Foot 63", "stade-gabriel-montpied"),
				Map.entry("Dijon FCO", "stade-gaston-gerard"),
				Map.entry("USL Dunkerque", "stade-marcel-tribut"),
				Map.entry("Grenoble Foot 38", "stade-des-alpes"),
				Map.entry("En Avant Guingamp", "stade-de-roudourou"),
				Map.entry("Stade lavallois", "stade-francis-le-basser"),
				Map.entry("FC Metz", "stade-saint-symphorien"),
				Map.entry("Montpellier HSC", "stade-de-la-mosson"),
				Map.entry("AS Nancy-Lorraine", "stade-marcel-picot"),
				Map.entry("FC Nantes", "stade-de-la-beaujoire"),
				Map.entry("Pau FC", "nouste-camp"),
				Map.entry("Red Star FC", "stade-bauer"),
				Map.entry("Stade de Reims", "stade-auguste-delaune"),
				Map.entry("Rodez AF", "stade-paul-lignon"),
				Map.entry("AS Saint-Étienne", "stade-geoffroy-guichard"),
				Map.entry("FC Sochaux-Montbéliard", "stade-auguste-bonal")));
	}

	@Test
	void keepsSlugsReadable() {
		assertThat(jdbc.sql("SELECT slug FROM stadium").query(String.class).list()).isNotEmpty()
			.doesNotHaveDuplicates()
			.allMatch(slug -> slug.matches("[a-z0-9]+(-[a-z0-9]+)*"));
	}

	@Test
	void placesEachStadiumInItsCountry() {
		List<Place> places = jdbc.sql("""
				SELECT s.slug, c.name AS country, ST_Y(s.location::geometry) AS latitude,
				       ST_X(s.location::geometry) AS longitude
				FROM stadium s JOIN country c ON c.code = s.country
				WHERE s.location IS NOT NULL
				""").query(Place.class).list();

		assertThat(places).isNotEmpty().allSatisfy(place -> {
			assertThat(BOUNDS).as("No bounds for %s", place.country()).containsKey(place.country());
			assertThat(BOUNDS.get(place.country()).contains(place)).as("%s outside %s", place.slug(), place.country())
				.isTrue();
		});
	}

	@Test
	void normalizesTextForTheSearch() {
		assertThat(searchText("  Saint-Étienne / L'Œuvre ")).isEqualTo("saint etienne l oeuvre");
		assertThat(searchText("%%")).isEmpty();
	}

	private String searchText(String value) {
		return jdbc.sql("SELECT search_text(:value)").param("value", value).query(String.class).single();
	}

	record Place(String slug, String country, double latitude, double longitude) {
	}

	record Bounds(double south, double north, double west, double east) {

		boolean contains(Place place) {
			return place.latitude() >= south && place.latitude() <= north && place.longitude() >= west
					&& place.longitude() <= east;
		}

	}

}
