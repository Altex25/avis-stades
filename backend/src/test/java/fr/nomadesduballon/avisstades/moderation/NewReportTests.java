package fr.nomadesduballon.avisstades.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.EnumSource.Mode;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import fr.nomadesduballon.avisstades.moderation.InvalidReportException.FieldError;

/**
 * Rules that a report follows before it is saved, without database nor Spring.
 */
class NewReportTests {

	@Test
	@DisplayName("Given a report without reason, when it is checked, then the reason is required")
	void requiresAReason() {
		assertThat(errorsOf(null, "Texte")).containsExactly(new FieldError("reason", "required"));
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "", "  \n " })
	@DisplayName("Given another reason without details, when the report is checked, then details are required")
	void requiresDetailsForAnotherReason(String details) {
		assertThat(errorsOf(ReportReason.OTHER, details)).containsExactly(new FieldError("details", "required"));
	}

	@ParameterizedTest
	@EnumSource(mode = Mode.EXCLUDE, names = "OTHER")
	@DisplayName("Given a listed reason without details, when the report is checked, then it is accepted")
	void acceptsAListedReasonAlone(ReportReason reason) {
		assertThat(NewReport.from(new ReportSubmission(reason, "  "))).isEqualTo(new NewReport(reason, null));
	}

	@Test
	@DisplayName("Given details at their longest, when the report is checked, then one more character is refused")
	void limitsTheDetails() {
		assertThat(NewReport.from(new ReportSubmission(ReportReason.OTHER, " " + "a".repeat(1000))).details())
			.hasSize(1000);
		assertThat(errorsOf(ReportReason.FAKE, "a".repeat(1001))).containsExactly(new FieldError("details", "too-long"));
	}

	@Test
	@DisplayName("Given several mistakes, when the report is checked, then they are all reported at once")
	void reportsEveryErrorAtOnce() {
		assertThat(errorsOf(null, "a\u0000")).containsExactly(new FieldError("reason", "required"),
				new FieldError("details", "invalid"));
	}

	private static List<FieldError> errorsOf(ReportReason reason, String details) {
		InvalidReportException refusal = catchThrowableOfType(InvalidReportException.class,
				() -> NewReport.from(new ReportSubmission(reason, details)));
		assertThat(refusal).as("refusal").isNotNull();
		return refusal.errors();
	}

}
