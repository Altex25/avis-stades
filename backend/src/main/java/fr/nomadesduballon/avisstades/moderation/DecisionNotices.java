package fr.nomadesduballon.avisstades.moderation;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What the module that sends e-mails needs to announce a decision. It is read when an e-mail is sent, so that no event
 * has to carry the statement nor the people concerned.
 */
public interface DecisionNotices {

	/**
	 * Finds a decision; it is absent once the review is erased, since there is nobody left to tell.
	 */
	Optional<Notice> of(UUID decisionId);

	/**
	 * Decision to announce. Its description leaves the statement out.
	 *
	 * @param authorId account that wrote the review
	 * @param stadiumId stadium of the review
	 * @param visitedOn day of the visit
	 * @param outcome what was decided
	 * @param ground rule that a hidden review breaks, or null
	 * @param statement explanation for the author, or null
	 * @param decidedAt date of the decision
	 * @param reporters accounts whose reports this decision closed, deleted ones left out; never to be shown
	 */
	record Notice(UUID authorId, UUID stadiumId, LocalDate visitedOn, DecisionOutcome outcome, ReportReason ground,
			String statement, Instant decidedAt, List<UUID> reporters) {

		@Override
		public String toString() {
			return "Notice[outcome=" + outcome + ", decidedAt=" + decidedAt + "]";
		}

	}

}
