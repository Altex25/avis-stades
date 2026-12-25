package fr.nomadesduballon.avisstades.moderation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import fr.nomadesduballon.avisstades.moderation.Decisions.StoredDecision;
import fr.nomadesduballon.avisstades.reviews.ReviewModeration;

/**
 * Reads the decisions to announce from the journal and the reviews.
 */
@Component
class StoredDecisionNotices implements DecisionNotices {

	private final Decisions decisions;

	private final Reports reports;

	private final ReviewModeration reviews;

	StoredDecisionNotices(Decisions decisions, Reports reports, ReviewModeration reviews) {
		this.decisions = decisions;
		this.reports = reports;
		this.reviews = reviews;
	}

	@Override
	public Optional<Notice> of(UUID decisionId) {
		return decisions.find(decisionId).flatMap(this::notice);
	}

	private Optional<Notice> notice(StoredDecision decision) {
		return reviews.find(List.of(decision.reviewId()))
			.stream()
			.findFirst()
			.map(review -> new Notice(review.authorId(), review.stadiumId(), review.content().visitedOn(),
					decision.outcome(), decision.ground(), decision.statement(), decision.decidedAt(),
					reports.reportersOf(decision.id())));
	}

}
