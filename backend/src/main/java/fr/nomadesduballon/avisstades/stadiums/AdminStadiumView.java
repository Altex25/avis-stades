package fr.nomadesduballon.avisstades.stadiums;

import java.time.Instant;

/**
 * Stadium as an administrator edits it.
 *
 * @param slug readable identifier used in addresses
 * @param name name in common use
 * @param city city where the stadium stands, in French
 * @param country country, in French
 * @param photo photo of its page, or null
 * @param lastChange last change of the photo, or null when there has never been one
 */
record AdminStadiumView(String slug, String name, String city, String country, StadiumPhoto photo,
		Change lastChange) {

	/**
	 * Change of the photo.
	 *
	 * @param action what was done
	 * @param changedAt when it was done
	 * @param authorPseudo administrator who did it, or null once the account is deleted
	 */
	record Change(StadiumPhotoChange.Action action, Instant changedAt, String authorPseudo) {
	}

}
