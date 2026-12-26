package fr.nomadesduballon.avisstades.photos;

import java.net.URI;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import fr.nomadesduballon.avisstades.photos.PhotoConverter.ConvertedPhoto;

/**
 * Keeps each photo as two files whose name cannot be guessed.
 */
@Service
class StoredPhotos implements PhotoStore {

	private static final Logger LOGGER = LoggerFactory.getLogger(StoredPhotos.class);

	private static final Duration THUMBNAIL_LIFE = Duration.ofHours(1);

	private static final Duration FULL_LIFE = Duration.ofMinutes(5);

	private final PhotoConverter converter;

	private final S3Storage storage;

	StoredPhotos(PhotoConverter converter, S3Storage storage) {
		this.converter = converter;
		this.storage = storage;
	}

	@Override
	public StoredPhoto store(byte[] jpeg, PhotoFormat format) {
		ConvertedPhoto photo = converter.convert(jpeg, format);
		UUID key = UUID.randomUUID();
		try {
			storage.put(small(key), photo.small());
			storage.put(large(key), photo.large());
		}
		catch (PhotosUnavailableException ex) {
			erase(List.of(key));
			throw ex;
		}
		return new StoredPhoto(key, photo.width(), photo.height());
	}

	@Override
	public Optional<URI> thumbnail(UUID key) {
		return storage.sign(small(key), THUMBNAIL_LIFE);
	}

	@Override
	public Optional<URI> full(UUID key) {
		return full(key, FULL_LIFE);
	}

	@Override
	public Optional<URI> full(UUID key, Duration life) {
		return storage.sign(large(key), life);
	}

	@Override
	public void discard(Collection<UUID> keys) {
		if (keys.isEmpty()) {
			return;
		}
		List<UUID> discarded = List.copyOf(keys);
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			erase(discarded);
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				erase(discarded);
			}
		});
	}

	private void erase(List<UUID> keys) {
		Thread.ofVirtual().name("photo-erasure").start(() -> {
			try {
				storage.delete(keys.stream().flatMap(key -> List.of(small(key), large(key)).stream()).toList());
			}
			catch (RuntimeException ex) {
				LOGGER.warn("{} discarded photos are left to the nightly cleanup", keys.size(), ex);
			}
		});
	}

	private static String small(UUID key) {
		return key + "/small.webp";
	}

	private static String large(UUID key) {
		return key + "/large.webp";
	}

}
