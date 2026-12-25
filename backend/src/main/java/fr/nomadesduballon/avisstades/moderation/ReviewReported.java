package fr.nomadesduballon.avisstades.moderation;

import java.time.Instant;
import java.util.UUID;

/**
 * A member has just reported a review. It carries neither their address, nor what they wrote, nor the identifier of the
 * report, which must not lead back to them once their account is deleted.
 *
 * @param reporterId account that sent it
 * @param stadiumId stadium of the reported review
 * @param reason why the review is reported
 * @param reportedAt date of the report
 */
public record ReviewReported(UUID reporterId, UUID stadiumId, ReportReason reason, Instant reportedAt) {
}
