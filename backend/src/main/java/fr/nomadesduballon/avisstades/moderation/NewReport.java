package fr.nomadesduballon.avisstades.moderation;

import java.util.ArrayList;
import java.util.List;

import fr.nomadesduballon.avisstades.PlainText;
import fr.nomadesduballon.avisstades.moderation.InvalidReportException.FieldError;

/**
 * Report that follows every rule and can be saved. Only {@link #from} creates one from what a member sends.
 *
 * @param reason why the review is reported
 * @param details plain text for the moderators, or null; mandatory when the reason is not in the list
 */
record NewReport(ReportReason reason, String details) {

	private static final int LONGEST_DETAILS = 1000;

	/**
	 * Checks what a member sends.
	 * @throws InvalidReportException with every invalid field
	 */
	static NewReport from(ReportSubmission submission) {
		List<FieldError> errors = new ArrayList<>();
		if (submission.reason() == null) {
			errors.add(new FieldError("reason", "required"));
		}
		String details = PlainText.clean(submission.details());
		if (details == null) {
			if (submission.reason() == ReportReason.OTHER) {
				errors.add(new FieldError("details", "required"));
			}
		}
		else if (details.length() > LONGEST_DETAILS) {
			errors.add(new FieldError("details", "too-long"));
		}
		else if (!PlainText.isStorable(details)) {
			errors.add(new FieldError("details", "invalid"));
		}
		if (!errors.isEmpty()) {
			throw new InvalidReportException(errors);
		}
		return new NewReport(submission.reason(), details);
	}

}
