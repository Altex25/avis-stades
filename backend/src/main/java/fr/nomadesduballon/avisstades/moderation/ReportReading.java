package fr.nomadesduballon.avisstades.moderation;

import java.net.URI;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import fr.nomadesduballon.avisstades.moderation.Decisions.StoredDecision;
import fr.nomadesduballon.avisstades.moderation.ModerationViews.DecisionView;
import fr.nomadesduballon.avisstades.moderation.ModerationViews.FileContent;
import fr.nomadesduballon.avisstades.moderation.ModerationViews.Journal;
import fr.nomadesduballon.avisstades.moderation.ModerationViews.Queue;
import fr.nomadesduballon.avisstades.moderation.ModerationViews.ReasonCount;
import fr.nomadesduballon.avisstades.moderation.ModerationViews.ReasonDetails;
import fr.nomadesduballon.avisstades.moderation.ModerationViews.ReportedReview;
import fr.nomadesduballon.avisstades.moderation.ModerationViews.ReviewFile;
import fr.nomadesduballon.avisstades.moderation.Reports.OpenCase;
import fr.nomadesduballon.avisstades.reviews.ReviewModeration;
import fr.nomadesduballon.avisstades.reviews.ReviewModeration.ModeratedReview;
import fr.nomadesduballon.avisstades.stadiums.StadiumDirectory;
import fr.nomadesduballon.avisstades.users.AccountPseudos;

/**
 * Gathers what moderators read: the queue, one review and the journal. Each answer comes from a single instant.
 */
@Service
class ReportReading {

	private static final int PAGE_SIZE = 20;

	private static final int EXCERPT_LENGTH = 120;

	private final Reports reports;

	private final Decisions decisions;

	private final ReviewModeration reviews;

	private final StadiumDirectory stadiums;

	private final AccountPseudos pseudos;

	ReportReading(Reports reports, Decisions decisions, ReviewModeration reviews, StadiumDirectory stadiums,
			AccountPseudos pseudos) {
		this.reports = reports;
		this.decisions = decisions;
		this.reviews = reviews;
		this.stadiums = stadiums;
		this.pseudos = pseudos;
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	Queue queue(int page) {
		List<OpenCase> cases = reports.open(PAGE_SIZE + 1, (long) page * PAGE_SIZE);
		List<OpenCase> shown = cases.subList(0, Math.min(cases.size(), PAGE_SIZE));
		List<UUID> ids = shown.stream().map(OpenCase::reviewId).toList();
		Map<UUID, ModeratedReview> found = reviews.find(ids)
			.stream()
			.collect(Collectors.toMap(review -> review.content().id(), Function.identity()));
		Map<UUID, List<ReasonCount>> reasons = reports.openReasons(ids);
		Map<UUID, String> names = stadiumNames(found.values().stream().map(ModeratedReview::stadiumId).toList());
		return new Queue(reports.openCount(), cases.size() > PAGE_SIZE,
				shown.stream().filter(open -> found.containsKey(open.reviewId())).map(open -> {
					ModeratedReview review = found.get(open.reviewId());
					return new ReportedReview(open.reviewId(), names.get(review.stadiumId()),
							excerpt(review.content().comment()), open.firstReportedAt(), reasons.get(open.reviewId()));
				}).toList());
	}

	/**
	 * Reads a review that was reported at least once, for this moderator. The author of the review does not read what
	 * members wrote, which could tell who they are.
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	ReviewFile file(UUID reviewId, UUID moderator) {
		List<ReasonDetails> open = reports.openDetails(reviewId);
		List<StoredDecision> past = decisions.about(reviewId);
		ModeratedReview review = reviews.find(List.of(reviewId))
			.stream()
			.findFirst()
			.filter(found -> !open.isEmpty() || !past.isEmpty())
			.orElseThrow(UnknownReportedReviewException::new);
		boolean own = review.authorId().equals(moderator);
		return new ReviewFile(new FileContent(review.content(), review.hidden()),
				stadiums.nameOf(review.stadiumId()).orElse(null), own,
				open.stream().mapToInt(ReasonDetails::count).sum(),
				own ? open.stream().map(reason -> new ReasonDetails(reason.reason(), reason.count(), List.of())).toList()
						: open,
				views(past));
	}

	/**
	 * Address of a whole photo of a review that was reported at least once.
	 */
	@Transactional(readOnly = true)
	URI photo(UUID reviewId, UUID photoId) {
		if (reports.openDetails(reviewId).isEmpty() && decisions.lastAbout(reviewId).isEmpty()) {
			throw new UnknownReportedReviewException();
		}
		return reviews.photo(reviewId, photoId).orElseThrow(UnknownReportedReviewException::new);
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	Journal journal(int page) {
		List<StoredDecision> latest = decisions.latest(PAGE_SIZE + 1, (long) page * PAGE_SIZE);
		return new Journal(latest.size() > PAGE_SIZE, views(latest.subList(0, Math.min(latest.size(), PAGE_SIZE))));
	}

	private List<DecisionView> views(List<StoredDecision> stored) {
		Map<UUID, String> names = stadiumNames(stored.stream().map(StoredDecision::stadiumId).toList());
		Map<UUID, String> moderators = pseudos
			.of(stored.stream().map(StoredDecision::moderatorId).filter(Objects::nonNull).distinct().toList());
		return stored.stream()
			.map(decision -> new DecisionView(decision.id(), decision.erased() ? null : decision.reviewId(),
					names.get(decision.stadiumId()), decision.outcome(), decision.ground(), decision.statement(),
					decision.moderatorId() == null ? null : moderators.get(decision.moderatorId()), decision.erased(),
					decision.decidedAt()))
			.toList();
	}

	private Map<UUID, String> stadiumNames(Collection<UUID> ids) {
		return ids.stream()
			.distinct()
			.collect(Collectors.toMap(Function.identity(), id -> stadiums.nameOf(id).orElse("")));
	}

	private static String excerpt(String comment) {
		if (comment == null) {
			return null;
		}
		String line = comment.replaceAll("\\s+", " ");
		return line.codePointCount(0, line.length()) <= EXCERPT_LENGTH ? line
				: line.substring(0, line.offsetByCodePoints(0, EXCERPT_LENGTH)).stripTrailing() + "…";
	}

}
