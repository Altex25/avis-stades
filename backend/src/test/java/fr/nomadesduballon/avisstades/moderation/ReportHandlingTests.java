package fr.nomadesduballon.avisstades.moderation;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import fr.nomadesduballon.avisstades.MutableClock;
import fr.nomadesduballon.avisstades.reviews.ReviewModeration;
import fr.nomadesduballon.avisstades.reviews.ReviewModeration.ModeratedReview;
import fr.nomadesduballon.avisstades.reviews.ReviewPage;

/**
 * Steps of a decision, with the reviews, the database and the events simulated.
 */
@ExtendWith(MockitoExtension.class)
class ReportHandlingTests {

	private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");

	private static final UUID MODERATOR = UUID.randomUUID();

	private static final UUID AUTHOR = UUID.randomUUID();

	private static final UUID REVIEW = UUID.randomUUID();

	private static final DecisionSubmission HIDE = new DecisionSubmission(DecisionOutcome.HIDDEN,
			ReportReason.OFFENSIVE, "Insultes", 2, null);

	private static final DecisionSubmission KEEP = new DecisionSubmission(DecisionOutcome.KEPT, null, null, 2, null);

	@Mock
	ReviewModeration reviews;

	@Mock
	Reports reports;

	@Mock
	Decisions decisions;

	@Mock
	ApplicationEventPublisher events;

	private ReportHandling handling;

	@BeforeEach
	void reportAReview() {
		handling = new ReportHandling(reviews, reports, decisions, events, new MutableClock(NOW));
		lenient().when(reviews.find(anyCollection())).thenReturn(List.of(review(false)));
		lenient().when(reports.close(eq(REVIEW), any())).thenReturn(2);
		lenient().when(reviews.hide(REVIEW)).thenReturn(true);
	}

	@Test
	@DisplayName("Given one's own review, when a moderator decides, then nothing changes")
	void refusesOnesOwnReview() {
		assertThatExceptionOfType(OwnReviewException.class)
			.isThrownBy(() -> handling.decide(AUTHOR, REVIEW, HIDE));

		verifyNoInteractions(reports, decisions, events);
	}

	@Test
	@DisplayName("Given a review that no longer exists, when a moderator decides, then it is refused")
	void refusesAnErasedReview() {
		when(reviews.find(anyCollection())).thenReturn(List.of());

		assertThatExceptionOfType(UnknownReportedReviewException.class)
			.isThrownBy(() -> handling.decide(MODERATOR, REVIEW, HIDE));
	}

	@Test
	@DisplayName("Given a report arrived meanwhile, when a moderator decides, then the decision is refused")
	void refusesAnOutdatedPage() {
		when(reports.close(eq(REVIEW), any())).thenReturn(3);

		assertThatExceptionOfType(OutdatedDecisionException.class)
			.isThrownBy(() -> handling.decide(MODERATOR, REVIEW, HIDE));

		verify(reviews, never()).hide(any());
		verifyNoInteractions(events);
	}

	@Test
	@DisplayName("Given a colleague decided meanwhile, when a moderator decides, then the decision is refused")
	void refusesAPageWithoutTheLastDecision() {
		UUID shown = UUID.randomUUID();
		when(decisions.lastAbout(REVIEW)).thenReturn(Optional.of(UUID.randomUUID()));

		for (UUID last : Arrays.asList(null, shown)) {
			assertThatExceptionOfType(OutdatedDecisionException.class).isThrownBy(() -> handling.decide(MODERATOR,
					REVIEW, new DecisionSubmission(DecisionOutcome.KEPT, null, null, 2, last)));
		}

		verifyNoInteractions(events);
	}

	@Test
	@DisplayName("Given a review already hidden, when a moderator keeps it, then the decision is refused")
	void refusesToKeepAHiddenReview() {
		when(reviews.find(anyCollection())).thenReturn(List.of(review(true)));

		assertThatExceptionOfType(OutdatedDecisionException.class)
			.isThrownBy(() -> handling.decide(MODERATOR, REVIEW, KEEP));

		verifyNoInteractions(events);
	}

	@Test
	@DisplayName("Given nothing to handle, when a moderator keeps the review, then the decision is refused")
	void refusesADecisionWithoutReport() {
		when(reports.close(eq(REVIEW), any())).thenReturn(0);

		assertThatExceptionOfType(OutdatedDecisionException.class).isThrownBy(() -> handling.decide(MODERATOR, REVIEW,
				new DecisionSubmission(DecisionOutcome.KEPT, null, null, 0, null)));
	}

	@Test
	@DisplayName("Given a review to hide, when a moderator decides, then it is hidden before it is announced")
	void hidesBeforeAnnouncing() {
		handling.decide(MODERATOR, REVIEW, HIDE);

		InOrder order = inOrder(decisions, reports, reviews, events);
		order.verify(reviews).lock(REVIEW);
		order.verify(reviews).find(anyCollection());
		order.verify(decisions).insert(any(), any(), eq(MODERATOR), any(), eq(NOW));
		order.verify(reports).close(eq(REVIEW), any());
		order.verify(reviews).hide(REVIEW);
		order.verify(events).publishEvent(any(ReviewModerated.class));
	}

	@Test
	@DisplayName("Given a review to keep, when a moderator decides, then the review itself is left alone")
	void leavesTheReviewAloneWhenItIsKept() {
		handling.decide(MODERATOR, REVIEW, KEEP);

		verify(reviews, never()).hide(any());
		verify(reviews, never()).restore(any());
		verify(events).publishEvent(any(ReviewModerated.class));
	}

	private static ModeratedReview review(boolean hidden) {
		ReviewPage.Review content = new ReviewPage.Review(REVIEW, "Marc62", LocalDate.of(2026, 11, 9), NOW, null,
				List.of(), null, null, null, false, List.of());
		return new ModeratedReview(content, UUID.randomUUID(), AUTHOR, hidden);
	}

}
