package fr.nomadesduballon.avisstades.stadiums;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import fr.nomadesduballon.avisstades.users.AccountDeleted;
import fr.nomadesduballon.avisstades.users.AccountPseudos;

/**
 * Keeps the photo changes of a deleted account without any link to it: as soon as it is announced, and at startup and
 * each night for what was missed, because an event whose handling failed is not sent again.
 */
@Component
class StadiumPhotoCleanup {

	private static final Logger LOGGER = LoggerFactory.getLogger(StadiumPhotoCleanup.class);

	private final StadiumPhotos photos;

	private final AccountPseudos accounts;

	StadiumPhotoCleanup(StadiumPhotos photos, AccountPseudos accounts) {
		this.photos = photos;
		this.accounts = accounts;
	}

	@ApplicationModuleListener
	void on(AccountDeleted event) {
		forget(event.accountId());
	}

	@EventListener(ApplicationReadyEvent.class)
	void catchUpAtStartup() {
		catchUp();
	}

	@Scheduled(cron = "${app.stadiums.cleanup-cron:0 50 3 * * *}")
	void catchUpEachNight() {
		catchUp();
	}

	void forget(UUID account) {
		photos.forgetAuthor(account);
	}

	/**
	 * A failure is logged and never stops the application.
	 */
	private void catchUp() {
		try {
			Set<UUID> authors = photos.authors();
			Set<UUID> missing = new HashSet<>(authors);
			missing.removeAll(accounts.of(authors).keySet());
			missing.forEach(this::forget);
		}
		catch (RuntimeException ex) {
			LOGGER.error("Deleted accounts could not be removed from the log of stadium photos", ex);
		}
	}

}
