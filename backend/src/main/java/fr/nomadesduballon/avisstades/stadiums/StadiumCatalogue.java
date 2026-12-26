package fr.nomadesduballon.avisstades.stadiums;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Read access to the stadium catalogue. Lists are sorted by slug, that is by name without accents.
 */
@Repository
class StadiumCatalogue implements StadiumDirectory {

	private static final String STADIUMS = """
			SELECT s.id, s.slug, s.name, s.city, c.name AS country, s.capacity,
			       ARRAY(SELECT k.name FROM club k WHERE k.stadium_id = s.id ORDER BY k.name) AS clubs
			FROM stadium s JOIN country c ON c.code = s.country
			""";

	private static final String WORDS = """
			WITH typed AS MATERIALIZED (
			    SELECT DISTINCT word FROM unnest(string_to_array(search_text(:typed), ' ')) AS word
			), searchable AS MATERIALIZED (
			    SELECT s.id, ' ' || search_text(concat_ws(' ', s.name, s.other_names, s.city, c.name,
			        (SELECT string_agg(concat_ws(' ', k.name, k.short_names), ' ')
			         FROM club k WHERE k.stadium_id = s.id))) AS words
			    FROM stadium s JOIN country c ON c.code = s.country
			)
			""";

	private static final String MATCHING = """
			JOIN searchable x ON x.id = s.id
			WHERE EXISTS (SELECT 1 FROM typed)
			  AND NOT EXISTS (SELECT 1 FROM typed t WHERE strpos(x.words, ' ' || t.word) = 0)
			""";

	private static final String SORTED = "ORDER BY s.slug COLLATE \"C\"";

	private final JdbcClient jdbc;

	private final StadiumPhotos photos;

	StadiumCatalogue(JdbcClient jdbc, StadiumPhotos photos) {
		this.jdbc = jdbc;
		this.photos = photos;
	}

	int count() {
		return jdbc.sql("SELECT count(*) FROM stadium").query(Integer.class).single();
	}

	List<StadiumSummary> all() {
		return jdbc.sql(STADIUMS + SORTED).query(StadiumCatalogue::summary).list();
	}

	/**
	 * Finds the stadiums for which every typed word starts a word of their names, city, country, clubs or club
	 * abbreviations, whatever the case, accents and punctuation. A search without any letter or digit finds nothing.
	 * Each text is normalised once, so that the cost does not grow with the number of typed words.
	 */
	List<StadiumSummary> search(String typed) {
		return jdbc.sql(WORDS + STADIUMS + MATCHING + SORTED)
			.param("typed", typed.replace('\0', ' '))
			.query(StadiumCatalogue::summary)
			.list();
	}

	/**
	 * Stadium with its photo. The photo is read once the first query is over: reading it for each row would hold two
	 * connections at once, and a few simultaneous visits would exhaust the pool.
	 */
	Optional<StadiumDetails> find(String slug) {
		return jdbc.sql(STADIUMS + "WHERE s.slug = :slug")
			.param("slug", slug.replace('\0', ' '))
			.query(StadiumCatalogue::details)
			.optional()
			.map(stadium -> stadium.with(photos.of(stadium.id()).orElse(null)));
	}

	@Override
	public boolean exists(UUID stadiumId) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM stadium WHERE id = :id)")
			.param("id", stadiumId)
			.query(Boolean.class)
			.single();
	}

	@Override
	public Optional<String> nameOf(UUID stadiumId) {
		return jdbc.sql("SELECT name FROM stadium WHERE id = :id").param("id", stadiumId).query(String.class).optional();
	}

	@Override
	public Map<UUID, StadiumLabel> labels(Collection<UUID> stadiumIds) {
		if (stadiumIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, StadiumLabel> labels = new HashMap<>();
		jdbc.sql("SELECT id, slug, name FROM stadium WHERE id IN (:ids)").param("ids", stadiumIds).query(row -> {
			labels.put(row.getObject("id", UUID.class), new StadiumLabel(row.getString("slug"), row.getString("name")));
		});
		return labels;
	}

	private static StadiumSummary summary(ResultSet row, int index) throws SQLException {
		return new StadiumSummary(row.getObject("id", UUID.class), row.getString("slug"), row.getString("name"),
				row.getString("city"), row.getString("country"), clubs(row));
	}

	private static StadiumDetails details(ResultSet row, int index) throws SQLException {
		return new StadiumDetails(row.getObject("id", UUID.class), row.getString("slug"), row.getString("name"),
				row.getString("city"), row.getString("country"), clubs(row), row.getObject("capacity", Integer.class),
				null);
	}

	private static List<String> clubs(ResultSet row) throws SQLException {
		return List.of((String[]) row.getArray("clubs").getArray());
	}

}
