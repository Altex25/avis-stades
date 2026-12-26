package fr.nomadesduballon.avisstades.moderation;

import java.util.UUID;

/**
 * A moderator has just decided about a review. What was decided, and for whom, is read from {@link DecisionNotices}.
 *
 * @param decisionId identifier of the decision
 */
public record ReviewModerated(UUID decisionId) {
}
