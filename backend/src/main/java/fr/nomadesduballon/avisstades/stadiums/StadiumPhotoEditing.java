package fr.nomadesduballon.avisstades.stadiums;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import fr.nomadesduballon.avisstades.photos.InvalidPhotoException;
import fr.nomadesduballon.avisstades.photos.PhotoFormat;
import fr.nomadesduballon.avisstades.photos.PhotoStore;
import fr.nomadesduballon.avisstades.photos.PhotosUnavailableException;
import fr.nomadesduballon.avisstades.stadiums.InvalidStadiumPhotoException.FieldError;
import fr.nomadesduballon.avisstades.stadiums.StadiumPhotoChange.Action;
import fr.nomadesduballon.avisstades.stadiums.StadiumPhotos.KeptPhoto;

/**
 * Adds, replaces, corrects and removes the photo of a stadium, and logs who did it. When two administrators change the
 * same photo, the last one wins and both changes are logged. The application log gives identifiers only.
 */
@Service
class StadiumPhotoEditing {

	private static final Logger LOGGER = LoggerFactory.getLogger(StadiumPhotoEditing.class);

	private final StadiumPhotos photos;

	private final PhotoStore store;

	private final TransactionTemplate transaction;

	private final Clock clock;

	StadiumPhotoEditing(StadiumPhotos photos, PhotoStore store, PlatformTransactionManager transactions, Clock clock) {
		this.photos = photos;
		this.store = store;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	/**
	 * Saves the photo and its credit. The file is converted and stored before the transaction, which would otherwise hold
	 * a connection for seconds; the former file is erased only once the new one is saved.
	 * @param file new photo, or null to keep the current one
	 * @throws InvalidStadiumPhotoException when a rule is broken; the current photo then stays
	 * @throws PhotosUnavailableException when the photo cannot be stored for now
	 */
	void save(UUID stadium, StadiumPhotoSubmission submission, byte[] file, UUID administrator) {
		List<FieldError> errors = new ArrayList<>();
		if (file == null && photos.find(stadium).isEmpty()) {
			errors.add(new FieldError("photo", "required"));
		}
		errors.addAll(PhotoCredit.errorsOf(submission));
		if (!errors.isEmpty()) {
			throw new InvalidStadiumPhotoException(errors);
		}
		PhotoCredit credit = PhotoCredit.of(submission);
		UUID stored = file == null ? null : store(file);
		transaction.executeWithoutResult(status -> save(stadium, credit, stored, administrator));
	}

	/**
	 * Removes the photo of a stadium, if it has one.
	 */
	void remove(UUID stadium, UUID administrator) {
		transaction.executeWithoutResult(status -> photos.findForChange(stadium).ifPresent(current -> {
			photos.remove(stadium);
			store.discard(List.of(current.key()));
			log(stadium, Action.REMOVED, administrator);
		}));
	}

	private UUID store(byte[] file) {
		try {
			return store.store(file, PhotoFormat.BANNER).key();
		}
		catch (InvalidPhotoException ex) {
			throw new InvalidStadiumPhotoException(List.of(new FieldError("photo", ex.code())));
		}
		catch (PhotosUnavailableException ex) {
			LOGGER.error("The photo of a stadium cannot be stored", ex);
			throw ex;
		}
	}

	private void save(UUID stadium, PhotoCredit credit, UUID stored, UUID administrator) {
		Optional<KeptPhoto> current = photos.findForChange(stadium);
		if (stored == null) {
			KeptPhoto kept = current.orElseThrow(
					() -> new InvalidStadiumPhotoException(List.of(new FieldError("photo", "required"))));
			if (!kept.credit().equals(credit)) {
				photos.save(stadium, new KeptPhoto(kept.key(), credit));
				log(stadium, Action.EDITED, administrator);
			}
			return;
		}
		photos.save(stadium, new KeptPhoto(stored, credit));
		current.ifPresent(former -> store.discard(List.of(former.key())));
		log(stadium, current.isPresent() ? Action.REPLACED : Action.ADDED, administrator);
	}

	private void log(UUID stadium, Action action, UUID administrator) {
		photos.log(stadium,
				new StadiumPhotoChange(action, clock.instant().truncatedTo(ChronoUnit.MICROS), administrator));
		LOGGER.info("Photo of stadium {} {} by account {}", stadium, action, administrator);
	}

}
