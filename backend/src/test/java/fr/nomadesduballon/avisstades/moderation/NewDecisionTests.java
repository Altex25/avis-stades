package fr.nomadesduballon.avisstades.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import fr.nomadesduballon.avisstades.moderation.InvalidDecisionException.FieldError;

/**
 * Rules that a decision follows before it is taken, without database nor Spring.
 */
class NewDecisionTests {

	private static final FieldError STATEMENT_REQUIRED = new FieldError("statement", "required");

	private static final FieldError GROUND_REQUIRED = new FieldError("ground", "required");

	@Test
	@DisplayName("Given a review to hide, when the decision is checked, then a ground and a statement are required")
	void requiresAGroundAndAStatementToHide() {
		assertThat(errorsOf(DecisionOutcome.HIDDEN, null, "  ")).containsExactly(GROUND_REQUIRED, STATEMENT_REQUIRED);
		assertThat(decision(DecisionOutcome.HIDDEN, ReportReason.FAKE, " Copié. ").statement()).isEqualTo("Copié.");
	}

	@Test
	@DisplayName("Given a review to restore, when the decision is checked, then a statement is required")
	void requiresAStatementToRestore() {
		assertThat(errorsOf(DecisionOutcome.RESTORED, null, null)).containsExactly(STATEMENT_REQUIRED);
	}

	@Test
	@DisplayName("Given a review to keep, when the decision is checked, then nothing else is required")
	void keepsAReviewWithoutStatement() {
		assertThat(decision(DecisionOutcome.KEPT, null, " ").statement()).isNull();
	}

	@Test
	@DisplayName("Given a ground for a review that is not hidden, when the decision is checked, then it is refused")
	void refusesAGroundWhenNothingIsHidden() {
		assertThat(errorsOf(DecisionOutcome.KEPT, ReportReason.FAKE, null))
			.containsExactly(new FieldError("ground", "invalid"));
	}

	@Test
	@DisplayName("Given a statement at its longest, when the decision is checked, then one more character is refused")
	void limitsTheStatement() {
		assertThat(decision(DecisionOutcome.RESTORED, null, "a".repeat(1000)).statement()).hasSize(1000);
		assertThat(errorsOf(DecisionOutcome.RESTORED, null, "a".repeat(1001)))
			.containsExactly(new FieldError("statement", "too-long"));
		assertThat(errorsOf(DecisionOutcome.RESTORED, null, "a\u0000"))
			.containsExactly(new FieldError("statement", "invalid"));
	}

	@Test
	@DisplayName("Given no outcome, when the decision is checked, then it is required")
	void requiresAnOutcome() {
		assertThat(errorsOf(null, null, "Texte")).containsExactly(new FieldError("outcome", "required"));
	}

	private static NewDecision decision(DecisionOutcome outcome, ReportReason ground, String statement) {
		return NewDecision.from(new DecisionSubmission(outcome, ground, statement, 1, null));
	}

	private static List<FieldError> errorsOf(DecisionOutcome outcome, ReportReason ground, String statement) {
		InvalidDecisionException refusal = catchThrowableOfType(InvalidDecisionException.class,
				() -> decision(outcome, ground, statement));
		assertThat(refusal).as("refusal").isNotNull();
		return refusal.errors();
	}

}
