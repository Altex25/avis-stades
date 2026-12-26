package fr.nomadesduballon.avisstades.moderation;

/**
 * What the team decides about a review.
 */
public enum DecisionOutcome {

	/** The reports are closed and the review stays published. */
	KEPT,

	/** The reports are closed and the review is no longer visible nor counted. */
	HIDDEN,

	/** A hidden review is published again. */
	RESTORED,

	/** An administrator erases the review for good. Moderators cannot decide it. */
	DELETED

}
