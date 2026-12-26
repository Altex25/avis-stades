package fr.nomadesduballon.avisstades.moderation;

import java.util.ArrayList;
import java.util.List;

import fr.nomadesduballon.avisstades.PlainText;
import fr.nomadesduballon.avisstades.moderation.InvalidDecisionException.FieldError;

/**
 * Decision that follows every rule. Only {@link #from} and {@link #deletion} create one from what is sent.
 *
 * @param outcome what is decided
 * @param ground rule that a hidden or deleted review breaks, null otherwise
 * @param statement explanation, or null when a review is kept without a word
 */
record NewDecision(DecisionOutcome outcome, ReportReason ground, String statement) {

	private static final int LONGEST_STATEMENT = 1000;

	/**
	 * Checks what a moderator sends.
	 * @throws InvalidDecisionException with every invalid field
	 */
	static NewDecision from(DecisionSubmission submission) {
		List<FieldError> errors = new ArrayList<>();
		DecisionOutcome outcome = submission.outcome();
		if (outcome == null) {
			errors.add(new FieldError("outcome", "required"));
		}
		else if (outcome == DecisionOutcome.DELETED) {
			errors.add(new FieldError("outcome", "invalid"));
		}
		else if (outcome != DecisionOutcome.HIDDEN && submission.ground() != null) {
			errors.add(new FieldError("ground", "invalid"));
		}
		return checked(outcome, submission.ground(), submission.statement(), errors);
	}

	/**
	 * Checks what an administrator sends to delete a review.
	 * @throws InvalidDecisionException with every invalid field
	 */
	static NewDecision deletion(ReportReason ground, String statement) {
		return checked(DecisionOutcome.DELETED, ground, statement, new ArrayList<>());
	}

	private static NewDecision checked(DecisionOutcome outcome, ReportReason ground, String given,
			List<FieldError> errors) {
		if (ground == null && (outcome == DecisionOutcome.HIDDEN || outcome == DecisionOutcome.DELETED)) {
			errors.add(new FieldError("ground", "required"));
		}
		String statement = PlainText.clean(given);
		if (statement == null) {
			if (outcome != null && outcome != DecisionOutcome.KEPT) {
				errors.add(new FieldError("statement", "required"));
			}
		}
		else if (statement.length() > LONGEST_STATEMENT) {
			errors.add(new FieldError("statement", "too-long"));
		}
		else if (!PlainText.isStorable(statement)) {
			errors.add(new FieldError("statement", "invalid"));
		}
		if (!errors.isEmpty()) {
			throw new InvalidDecisionException(errors);
		}
		return new NewDecision(outcome, ground, statement);
	}

}
