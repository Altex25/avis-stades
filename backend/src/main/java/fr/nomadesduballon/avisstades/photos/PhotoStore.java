package fr.nomadesduballon.avisstades.photos;

import java.net.URI;
import java.time.Duration;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/**
 * Keeps photos for the other modules, without any metadata. Whoever stores a photo keeps its key, and says so through
 * {@link PhotoUsage}: files whose key nobody uses are erased.
 */
public interface PhotoStore {

	/**
	 * Converts and stores a photo that comes with a text.
	 * @see #store(byte[], PhotoFormat)
	 */
	default StoredPhoto store(byte[] jpeg) {
		return store(jpeg, PhotoFormat.ILLUSTRATION);
	}

	/**
	 * Converts and stores a photo. It takes a few seconds: call it outside any transaction.
	 * @throws InvalidPhotoException when the file is not a JPEG within the limits, or does not suit the format
	 * @throws PhotosUnavailableException when it cannot be converted or stored for now
	 */
	StoredPhoto store(byte[] jpeg, PhotoFormat format);

	/**
	 * Address of the small version, valid for an hour; absent when no storage is set up.
	 */
	Optional<URI> thumbnail(UUID key);

	/**
	 * Address of the whole photo, valid for five minutes; absent when no storage is set up.
	 */
	Optional<URI> full(UUID key);

	/**
	 * Address of the whole photo, valid for this long; absent when no storage is set up.
	 */
	Optional<URI> full(UUID key, Duration life);

	/**
	 * Erases photos in the background, once the current transaction, if any, is committed. A failure is made up for by
	 * the nightly cleanup.
	 */
	void discard(Collection<UUID> keys);

	/**
	 * Photo that has been stored.
	 *
	 * @param key random identifier of its files
	 * @param width width in pixels of the whole photo
	 * @param height height in pixels of the whole photo
	 */
	record StoredPhoto(UUID key, int width, int height) {
	}

}
