package fr.nomadesduballon.avisstades.reviews;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Tells authors why their reviews are hidden. The moderation provides it: it already depends on the reviews, which
 * cannot depend on it in return.
 */
public interface HidingReasons {

	/**
	 * Why each of these reviews is hidden; those whose last decision is not to hide them are absent.
	 */
	Map<UUID, Hiding> of(Collection<UUID> reviewIds);

	/**
	 * Decision to hide a review, as its author may read it.
	 *
	 * @param ground reason, among those of the reports
	 * @param statement explanation written by the moderation
	 */
	record Hiding(Instant decidedAt, String ground, String statement) {
	}

}
