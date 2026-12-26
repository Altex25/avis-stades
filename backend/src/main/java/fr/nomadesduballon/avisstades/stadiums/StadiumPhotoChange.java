package fr.nomadesduballon.avisstades.stadiums;

import java.time.Instant;
import java.util.UUID;

/**
 * Entry of the log of stadium photos.
 *
 * @param action what was done
 * @param changedAt when it was done
 * @param authorId administrator who did it, or null once the account is deleted
 */
record StadiumPhotoChange(Action action, Instant changedAt, UUID authorId) {

	/**
	 * What an administrator did to a photo; {@code EDITED} keeps the file and changes its credit or its framing.
	 */
	enum Action {

		ADDED, REPLACED, EDITED, REMOVED

	}

}
