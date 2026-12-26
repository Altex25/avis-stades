package fr.nomadesduballon.avisstades.moderation;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import fr.nomadesduballon.avisstades.moderation.Decisions.StoredDecision;
import fr.nomadesduballon.avisstades.reviews.HidingReasons;

/**
 * Reads from the journal why reviews are hidden, without the name of the moderator.
 */
@Component
class StoredHidingReasons implements HidingReasons {

	private final Decisions decisions;

	StoredHidingReasons(Decisions decisions) {
		this.decisions = decisions;
	}

	@Override
	public Map<UUID, Hiding> of(Collection<UUID> reviewIds) {
		return decisions.lastAbout(reviewIds)
			.stream()
			.filter(decision -> decision.outcome() == DecisionOutcome.HIDDEN)
			.collect(Collectors.toMap(StoredDecision::reviewId, decision -> new Hiding(decision.decidedAt(),
					decision.ground().name(), decision.statement())));
	}

}
