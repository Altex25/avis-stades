package fr.nomadesduballon.avisstades.moderation;

import java.time.Instant;

/**
 * How much work waits for the moderators.
 */
public interface ModerationQueue {

	/**
	 * Counts the reviews waiting for a decision.
	 * @param before a review whose first open report is older than this has waited for long
	 */
	Waiting waiting(Instant before);

	/**
	 * Reviews waiting for a decision.
	 *
	 * @param reviews how many wait
	 * @param older how many of them have waited for long
	 */
	record Waiting(int reviews, int older) {
	}

}
