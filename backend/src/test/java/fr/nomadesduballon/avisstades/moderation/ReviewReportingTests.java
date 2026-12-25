package fr.nomadesduballon.avisstades.moderation;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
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
import fr.nomadesduballon.avisstades.reviews.ReviewDirectory;
import fr.nomadesduballon.avisstades.reviews.ReviewDirectory.PublishedReview;

/**
 * Steps of a report, with the reviews, the database and the events simulated.
 */
@ExtendWith(MockitoExtension.class)
class ReviewReportingTests {

	private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");

	private static final UUID REPORTER = UUID.randomUUID();

	private static final UUID AUTHOR = UUID.randomUUID();

	private static final UUID REVIEW = UUID.randomUUID();

	private static final UUID STADIUM = UUID.randomUUID();

	private static final ReportSubmission FAKE = new ReportSubmission(ReportReason.FAKE, null);

	private final MutableClock clock = new MutableClock(NOW);

	@Mock
	ReviewDirectory reviews;

	@Mock
	Reports reports;

	@Mock
	ApplicationEventPublisher events;

	private ReviewReporting reporting;

	@BeforeEach
	void publishAReview() {
		reporting = new ReviewReporting(reviews, reports, events, clock);
		lenient().when(reviews.holdPublished(REVIEW)).thenReturn(Optional.of(new PublishedReview(REVIEW, STADIUM, AUTHOR)));
		lenient().when(reports.insert(any(), any(), any(), any(), any())).thenReturn(true);
	}

	@Test
	@DisplayName("Given a review that is not published, when it is reported, then nothing is saved")
	void refusesAReviewThatIsNotPublished() {
		UUID hidden = UUID.randomUUID();
		when(reviews.holdPublished(hidden)).thenReturn(Optional.empty());

		assertThatExceptionOfType(ReviewNotPublishedException.class)
			.isThrownBy(() -> reporting.report(REPORTER, hidden, FAKE));

		verifyNoInteractions(reports, events);
	}

	@Test
	@DisplayName("Given one's own review, when it is reported, then nothing is saved")
	void refusesTheAuthorsOwnReview() {
		assertThatExceptionOfType(OwnReviewException.class).isThrownBy(() -> reporting.report(AUTHOR, REVIEW, FAKE));

		verifyNoInteractions(reports, events);
	}

	@Test
	@DisplayName("Given a review already reported by this account, when it is reported again, then it is refused")
	void refusesASecondReport() {
		when(reports.insert(any(), any(), any(), any(), any())).thenReturn(false);

		assertThatExceptionOfType(AlreadyReportedException.class)
			.isThrownBy(() -> reporting.report(REPORTER, REVIEW, FAKE));

		verifyNoInteractions(events);
	}

	@Test
	@DisplayName("Given a valid report, when it is saved, then it is announced afterwards")
	void announcesTheReportAfterSaving() {
		reporting.report(REPORTER, REVIEW, FAKE);

		InOrder order = inOrder(reports, events);
		order.verify(reports)
			.insert(any(UUID.class), eq(REVIEW), eq(REPORTER), eq(new NewReport(ReportReason.FAKE, null)), eq(NOW));
		order.verify(events).publishEvent(any(ReviewReported.class));
	}

	@Test
	@DisplayName("Given ten attempts within an hour, refused ones included, when an eleventh comes, then it has to wait")
	void limitsTheNumberOfReports() {
		when(reports.insert(any(), any(), any(), any(), any())).thenReturn(true, false, true);
		for (int sent = 0; sent < 10; sent++) {
			try {
				reporting.report(REPORTER, REVIEW, FAKE);
			}
			catch (AlreadyReportedException expected) {
				continue;
			}
		}

		assertThatExceptionOfType(TooManyReportsException.class)
			.isThrownBy(() -> reporting.report(REPORTER, REVIEW, FAKE));
		reporting.report(UUID.randomUUID(), REVIEW, FAKE);
		clock.advance(Duration.ofHours(1));
		reporting.report(REPORTER, REVIEW, FAKE);
	}

}
