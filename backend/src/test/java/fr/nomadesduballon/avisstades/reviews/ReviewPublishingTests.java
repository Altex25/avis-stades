package fr.nomadesduballon.avisstades.reviews;

import static fr.nomadesduballon.avisstades.reviews.NewReviewBuilder.aReview;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;

import fr.nomadesduballon.avisstades.MutableClock;
import fr.nomadesduballon.avisstades.photos.InvalidPhotoException;
import fr.nomadesduballon.avisstades.photos.PhotoStore;
import fr.nomadesduballon.avisstades.photos.PhotoStore.StoredPhoto;
import fr.nomadesduballon.avisstades.reviews.InvalidReviewException.FieldError;
import fr.nomadesduballon.avisstades.stadiums.StadiumDirectory;

/**
 * Steps of a publication, with the database, the catalogue and the events simulated.
 */
@ExtendWith(MockitoExtension.class)
class ReviewPublishingTests {

	private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");

	private static final UUID AUTHOR = UUID.randomUUID();

	private static final UUID STADIUM = UUID.randomUUID();

	private static final byte[] FILE = { 1 };

	private final MutableClock clock = new MutableClock(NOW);

	@Mock
	StadiumDirectory stadiums;

	@Mock
	NewReviews newReviews;

	@Mock
	PublishedReviews publishedReviews;

	@Mock
	ReviewPhotos photos;

	@Mock
	PhotoStore store;

	@Mock
	PlatformTransactionManager transactions;

	@Mock
	ApplicationEventPublisher events;

	private ReviewPublishing publishing;

	@BeforeEach
	void knowTheStadium() {
		publishing = new ReviewPublishing(stadiums, newReviews, publishedReviews, photos, store, events,
				transactions, clock);
		lenient().when(stadiums.exists(STADIUM)).thenReturn(true);
		lenient().when(newReviews.insert(any(), any(), any(), any())).thenReturn(true);
	}

	@Test
	@DisplayName("Given an unknown stadium, when a review is sent, then it is refused and nothing is saved")
	void refusesAnUnknownStadium() {
		UUID unknown = UUID.randomUUID();

		assertThatExceptionOfType(UnknownStadiumException.class)
			.isThrownBy(() -> publishing.publish(AUTHOR, unknown, aReview().submission(), List.of()));

		verifyNoInteractions(newReviews, events);
	}

	@Test
	@DisplayName("Given an invalid review, when it is sent, then it is refused and nothing is saved")
	void refusesAnInvalidReview() {
		assertThatExceptionOfType(InvalidReviewException.class)
			.isThrownBy(() -> publishing.publish(AUTHOR, STADIUM, aReview().withVisitedOn(null).submission(), List.of()));

		verifyNoInteractions(newReviews, events);
	}

	@Test
	@DisplayName("Given a review already saved, when the same identifier is sent again, then no duplicate is created")
	void returnsTheExistingReviewWhenTheSameIdIsSentAgain() {
		UUID id = UUID.randomUUID();
		ReviewPage.Review existing = review(id);
		when(newReviews.authorOf(id)).thenReturn(Optional.of(AUTHOR));
		when(publishedReviews.find(id)).thenReturn(existing);

		for (int attempt = 0; attempt < 20; attempt++) {
			ReviewPublishing.Publication publication = publishing.publish(AUTHOR, STADIUM,
					aReview().withId(id).submission(), List.of());

			assertThat(publication.created()).isFalse();
			assertThat(publication.review()).isEqualTo(existing);
		}

		verify(newReviews, never()).insert(any(), any(), any(), any());
		verifyNoInteractions(events);
	}

	@Test
	@DisplayName("Given two copies sent at once, when the database refuses the second, then the first one is returned")
	void returnsTheReviewSavedMeanwhile() {
		UUID id = UUID.randomUUID();
		ReviewPage.Review existing = review(id);
		when(newReviews.authorOf(id)).thenReturn(Optional.empty(), Optional.of(AUTHOR));
		when(newReviews.insert(any(), any(), any(), any())).thenReturn(false);
		when(publishedReviews.find(id)).thenReturn(existing);

		ReviewPublishing.Publication publication = publishing.publish(AUTHOR, STADIUM,
				aReview().withId(id).submission(), List.of());

		assertThat(publication).isEqualTo(new ReviewPublishing.Publication(existing, false));
		verifyNoInteractions(events);
	}

	@Test
	@DisplayName("Given the identifier of someone else's review, when it is sent, then it is refused")
	void refusesTheIdentifierOfSomeoneElse() {
		UUID id = UUID.randomUUID();
		when(newReviews.authorOf(id)).thenReturn(Optional.of(UUID.randomUUID()));

		assertThatExceptionOfType(ReviewIdentifierConflictException.class)
			.isThrownBy(() -> publishing.publish(AUTHOR, STADIUM, aReview().withId(id).submission(), List.of()));

		verifyNoInteractions(publishedReviews, events);
	}

	@Test
	@DisplayName("Given a review of the same author, stadium and day, when a second one is sent, then it is refused")
	void refusesASecondReviewOfTheSameVisit() {
		when(newReviews.insert(any(), any(), any(), any())).thenReturn(false);
		when(newReviews.authorOf(any())).thenReturn(Optional.empty());

		assertThatExceptionOfType(VisitAlreadyReviewedException.class)
			.isThrownBy(() -> publishing.publish(AUTHOR, STADIUM, aReview().submission(), List.of()));

		verifyNoInteractions(events);
	}

	@Test
	@DisplayName("Given a valid review, when it is saved, then its publication is announced afterwards")
	void publishesTheEventAfterSaving() {
		UUID id = UUID.randomUUID();

		ReviewPublishing.Publication publication = publishing.publish(AUTHOR, STADIUM,
				aReview().withId(id).submission(), List.of());

		assertThat(publication.created()).isTrue();
		InOrder order = inOrder(newReviews, events);
		order.verify(newReviews).insert(eq(AUTHOR), eq(STADIUM), eq(NOW), any(NewReview.class));
		order.verify(events).publishEvent(new ReviewPublished(id, STADIUM));
	}

	@Test
	@DisplayName("Given a review with photos, when the database refuses it, then the stored photos are discarded")
	void discardsThePhotosOfARefusedReview() {
		StoredPhoto first = new StoredPhoto(UUID.randomUUID(), 20, 10);
		StoredPhoto second = new StoredPhoto(UUID.randomUUID(), 20, 10);
		when(store.store(any())).thenReturn(first, second);
		when(newReviews.insert(any(), any(), any(), any())).thenReturn(false);
		when(newReviews.authorOf(any())).thenReturn(Optional.empty());

		assertThatExceptionOfType(VisitAlreadyReviewedException.class).isThrownBy(() -> publishing.publish(AUTHOR,
				STADIUM, aReview().withPhoto("Tribune").withPhoto(null).submission(), List.of(FILE, FILE)));

		verify(store).discard(List.of(first.key(), second.key()));
	}

	@Test
	@DisplayName("Given a commit whose outcome is unknown, when it fails, then the photos are left to the nightly cleanup")
	void keepsThePhotosWhenTheOutcomeIsUnknown() {
		when(store.store(any())).thenReturn(new StoredPhoto(UUID.randomUUID(), 20, 10));
		doNothing().doThrow(new TransactionSystemException("Connection lost")).when(transactions).commit(any());

		assertThatExceptionOfType(TransactionSystemException.class).isThrownBy(() -> publishing.publish(AUTHOR,
				STADIUM, aReview().withPhoto("Tribune").submission(), List.of(FILE)));

		verify(store, never()).discard(any());
	}

	@Test
	@DisplayName("Given a second photo that is refused, when a review is sent, then the first one is discarded")
	void namesTheRefusedPhoto() {
		StoredPhoto first = new StoredPhoto(UUID.randomUUID(), 20, 10);
		InvalidPhotoException refusal = mock(InvalidPhotoException.class);
		when(refusal.code()).thenReturn("invalid");
		when(store.store(any())).thenReturn(first).thenThrow(refusal);

		assertThatExceptionOfType(InvalidReviewException.class)
			.isThrownBy(() -> publishing.publish(AUTHOR, STADIUM,
					aReview().withPhoto("Tribune").withPhoto(null).submission(), List.of(FILE, FILE)))
			.satisfies(refused -> assertThat(refused.errors()).containsExactly(new FieldError("photos.1", "invalid")));

		verify(store).discard(List.of(first.key()));
		verify(newReviews, never()).insert(any(), any(), any(), any());
	}

	@Test
	@DisplayName("Given too many reviews within an hour, when photos are sent, then they are not even converted")
	void convertsNothingBeyondTheLimit() {
		for (int sent = 0; sent < 10; sent++) {
			publishing.publish(AUTHOR, STADIUM, aReview().submission(), List.of());
		}

		assertThatExceptionOfType(TooManyReviewsException.class).isThrownBy(() -> publishing.publish(AUTHOR, STADIUM,
				aReview().withPhoto("Tribune").submission(), List.of(FILE)));

		verify(store, never()).store(any());
	}

	@Test
	@DisplayName("Given ten reviews within an hour, when an eleventh is sent, then it has to wait")
	void limitsTheNumberOfReviews() {
		for (int sent = 0; sent < 10; sent++) {
			publishing.publish(AUTHOR, STADIUM, aReview().submission(), List.of());
		}

		assertThatExceptionOfType(TooManyReviewsException.class)
			.isThrownBy(() -> publishing.publish(AUTHOR, STADIUM, aReview().submission(), List.of()));
		assertThat(publishing.publish(UUID.randomUUID(), STADIUM, aReview().submission(), List.of()).created()).isTrue();
		clock.advance(Duration.ofHours(1));
		assertThat(publishing.publish(AUTHOR, STADIUM, aReview().submission(), List.of()).created()).isTrue();
	}

	@Test
	@DisplayName("Given half past midnight in Paris, when a visit of the new day is sent, then it is accepted")
	void usesTheDayInParis() {
		ReviewPublishing atNight = new ReviewPublishing(stadiums, newReviews, publishedReviews, photos, store, events, transactions,
				new MutableClock(Instant.parse("2026-12-24T23:30:00Z")));

		assertThat(atNight.publish(AUTHOR, STADIUM, aReview().withVisitedOn(LocalDate.of(2026, 12, 25)).submission(), List.of())
			.created()).isTrue();
		assertThatExceptionOfType(InvalidReviewException.class).isThrownBy(() -> atNight.publish(AUTHOR, STADIUM,
				aReview().withVisitedOn(LocalDate.of(2026, 12, 26)).submission(), List.of()));
	}

	private static ReviewPage.Review review(UUID id) {
		return new ReviewPage.Review(id, "Marc62", LocalDate.of(2026, 12, 20), NOW, null, List.of(), null, null, null,
				false, List.of());
	}

}
