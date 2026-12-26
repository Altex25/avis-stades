package fr.nomadesduballon.avisstades.photos;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import fr.nomadesduballon.avisstades.photos.S3Storage.StoredFile;

/**
 * Erases the files that nobody uses, left by a publication that failed or by an erasure that did not reach the storage.
 * Files of the last day are left alone, as their review may be about to be saved. If a module cannot tell what it uses,
 * nothing is erased.
 */
@Component
class PhotoCleanup {

	private static final Logger LOGGER = LoggerFactory.getLogger(PhotoCleanup.class);

	private static final Duration SAFETY = Duration.ofDays(1);

	private final S3Storage storage;

	private final List<PhotoUsage> usages;

	private final Clock clock;

	PhotoCleanup(S3Storage storage, List<PhotoUsage> usages, Clock clock) {
		this.storage = storage;
		this.usages = usages;
		this.clock = clock;
	}

	/**
	 * Cleans in the background, so that a storage that does not answer never delays the startup.
	 */
	@EventListener(ApplicationReadyEvent.class)
	void cleanAtStartup() {
		Thread.ofVirtual().name("photo-cleanup").start(this::eraseUnused);
	}

	@Scheduled(cron = "${app.photos.cleanup-cron:0 15 4 * * *}")
	void eraseUnused() {
		if (usages.isEmpty()) {
			return;
		}
		Instant limit = clock.instant().minus(SAFETY);
		try {
			storage.list(files -> eraseUnusedOf(files.stream().filter(file -> file.modifiedAt().isBefore(limit)).toList()));
		}
		catch (RuntimeException ex) {
			LOGGER.error("Unused photos could not be erased", ex);
		}
	}

	private void eraseUnusedOf(List<StoredFile> files) {
		Map<String, UUID> keys = new HashMap<>();
		files.forEach(file -> keyOf(file.name()).ifPresent(key -> keys.put(file.name(), key)));
		if (keys.isEmpty()) {
			return;
		}
		Set<UUID> searched = Set.copyOf(keys.values());
		Set<UUID> used = new HashSet<>();
		usages.forEach(usage -> used.addAll(usage.used(searched)));
		keys.values().removeAll(used);
		if (!keys.isEmpty()) {
			storage.delete(keys.keySet());
			LOGGER.info("{} unused photo files erased", keys.size());
		}
	}

	private static Optional<UUID> keyOf(String name) {
		try {
			return Optional.of(UUID.fromString(name.replaceAll("/.*", "")));
		}
		catch (IllegalArgumentException ex) {
			return Optional.empty();
		}
	}

}
