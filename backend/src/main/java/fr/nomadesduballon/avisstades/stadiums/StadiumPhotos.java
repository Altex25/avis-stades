package fr.nomadesduballon.avisstades.stadiums;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import fr.nomadesduballon.avisstades.photos.PhotoStore;
import fr.nomadesduballon.avisstades.photos.PhotoUsage;

/**
 * Photos of the stadiums, one at most for each, and the log of their changes. The files are kept by the photos module.
 */
@Repository
class StadiumPhotos implements PhotoUsage {

	private static final Duration ADDRESS_LIFE = Duration.ofHours(1);

	private final JdbcClient jdbc;

	private final PhotoStore store;

	StadiumPhotos(JdbcClient jdbc, PhotoStore store) {
		this.jdbc = jdbc;
		this.store = store;
	}

	/**
	 * Photo of a stadium, with addresses that show it for an hour.
	 */
	Optional<StadiumPhoto> of(UUID stadiumId) {
		return find(stadiumId).map(photo -> new StadiumPhoto(store.thumbnail(photo.key()).orElse(null),
				store.full(photo.key(), ADDRESS_LIFE).orElse(null), photo.credit().framing(), photo.credit().author(),
				photo.credit().licence(), photo.credit().source()));
	}

	/**
	 * Photo kept for a stadium.
	 */
	Optional<KeptPhoto> find(UUID stadiumId) {
		return jdbc.sql("SELECT * FROM stadium_photo WHERE stadium_id = :stadium")
			.param("stadium", stadiumId)
			.query(StadiumPhotos::kept)
			.optional();
	}

	/**
	 * Same as {@link #find}, but the changes of this photo wait until the transaction of the caller ends.
	 */
	Optional<KeptPhoto> findForChange(UUID stadiumId) {
		jdbc.sql("SELECT id FROM stadium WHERE id = :stadium FOR NO KEY UPDATE")
			.param("stadium", stadiumId)
			.query(UUID.class)
			.single();
		return find(stadiumId);
	}

	void save(UUID stadiumId, KeptPhoto photo) {
		jdbc.sql("""
				INSERT INTO stadium_photo (stadium_id, photo_key, framing, author, licence, source)
				VALUES (:stadium, :key, :framing, :author, :licence, :source)
				ON CONFLICT (stadium_id) DO UPDATE SET photo_key = EXCLUDED.photo_key, framing = EXCLUDED.framing,
				    author = EXCLUDED.author, licence = EXCLUDED.licence, source = EXCLUDED.source
				""")
			.param("stadium", stadiumId)
			.param("key", photo.key())
			.param("framing", photo.credit().framing().name())
			.param("author", photo.credit().author())
			.param("licence", photo.credit().licence().name())
			.param("source", photo.credit().source())
			.update();
	}

	void remove(UUID stadiumId) {
		jdbc.sql("DELETE FROM stadium_photo WHERE stadium_id = :stadium").param("stadium", stadiumId).update();
	}

	/**
	 * Stadiums that have a photo.
	 */
	Set<UUID> stadiums() {
		return new HashSet<>(jdbc.sql("SELECT stadium_id FROM stadium_photo").query(UUID.class).list());
	}

	void log(UUID stadiumId, StadiumPhotoChange change) {
		jdbc.sql("""
				INSERT INTO stadium_photo_change (id, stadium_id, author_id, action, changed_at)
				VALUES (:id, :stadium, :author, :action, :changedAt)
				""")
			.param("id", UUID.randomUUID())
			.param("stadium", stadiumId)
			.param("author", change.authorId())
			.param("action", change.action().name())
			.param("changedAt", change.changedAt().atOffset(ZoneOffset.UTC))
			.update();
	}

	Optional<StadiumPhotoChange> lastChange(UUID stadiumId) {
		return jdbc.sql("""
				SELECT action, changed_at, author_id FROM stadium_photo_change
				WHERE stadium_id = :stadium ORDER BY changed_at DESC LIMIT 1
				""")
			.param("stadium", stadiumId)
			.query((row, index) -> new StadiumPhotoChange(
					StadiumPhotoChange.Action.valueOf(row.getString("action")),
					row.getObject("changed_at", OffsetDateTime.class).toInstant(),
					row.getObject("author_id", UUID.class)))
			.optional();
	}

	/**
	 * Accounts named in the log.
	 */
	Set<UUID> authors() {
		return new HashSet<>(
				jdbc.sql("SELECT DISTINCT author_id FROM stadium_photo_change WHERE author_id IS NOT NULL")
					.query(UUID.class)
					.list());
	}

	/**
	 * Keeps the changes made by an account without any link to it.
	 */
	void forgetAuthor(UUID accountId) {
		jdbc.sql("UPDATE stadium_photo_change SET author_id = NULL WHERE author_id = :account")
			.param("account", accountId)
			.update();
	}

	@Override
	public Set<UUID> used(Collection<UUID> keys) {
		if (keys.isEmpty()) {
			return Set.of();
		}
		List<UUID> used = jdbc.sql("SELECT photo_key FROM stadium_photo WHERE photo_key IN (:keys)")
			.param("keys", keys)
			.query(UUID.class)
			.list();
		return new HashSet<>(used);
	}

	private static KeptPhoto kept(ResultSet row, int index) throws SQLException {
		return new KeptPhoto(row.getObject("photo_key", UUID.class),
				new PhotoCredit(row.getString("author"), PhotoLicence.valueOf(row.getString("licence")),
						row.getString("source"), PhotoFraming.valueOf(row.getString("framing"))));
	}

	/**
	 * Photo as it is kept.
	 *
	 * @param key identifier of its files
	 * @param credit who took it, how it may be used and how it is framed
	 */
	record KeptPhoto(UUID key, PhotoCredit credit) {
	}

}
