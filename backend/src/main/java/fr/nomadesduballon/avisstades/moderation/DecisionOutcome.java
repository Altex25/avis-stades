package fr.nomadesduballon.avisstades.moderation;

/**
 * What a moderator decides about a review.
 */
public enum DecisionOutcome {

	/** The reports are closed and the review stays published. */
	KEPT,

	/** The reports are closed and the review is no longer visible nor counted. */
	HIDDEN,

	/** A hidden review is published again. */
	RESTORED

}
