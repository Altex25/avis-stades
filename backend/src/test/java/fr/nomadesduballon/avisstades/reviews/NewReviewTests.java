package fr.nomadesduballon.avisstades.reviews;

import static fr.nomadesduballon.avisstades.reviews.NewReviewBuilder.TODAY;
import static fr.nomadesduballon.avisstades.reviews.NewReviewBuilder.aReview;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.EnumSource.Mode;
import org.junit.jupiter.params.provider.ValueSource;

import fr.nomadesduballon.avisstades.reviews.InvalidReviewException.FieldError;

/**
 * Rules that a review follows before it is saved, without database nor Spring.
 */
class NewReviewTests {

	@ParameterizedTest
	@ValueSource(strings = { "0", "6", "-1", "1E+1000000" })
	@DisplayName("Given a rating outside 1 to 5, when the review is checked, then the rating is refused")
	void refusesARatingOutsideOneToFive(String value) {
		NewReviewBuilder review = aReview().withRating(Criterion.ACCESS, value);

		assertThat(errorsOf(review)).containsExactly(new FieldError("ratings.ACCESS", "invalid"));
	}

	@Test
	@DisplayName("Given a rating of 4.5, when the review is checked, then it is refused rather than rounded")
	void refusesARatingThatIsNotWhole() {
		NewReviewBuilder review = aReview().withRating(Criterion.COMFORT, "4.5");

		assertThat(errorsOf(review)).containsExactly(new FieldError("ratings.COMFORT", "invalid"));
	}

	@ParameterizedTest
	@ValueSource(ints = { 1, 5 })
	@DisplayName("Given the lowest or the highest rating, when the review is checked, then it is accepted")
	void acceptsBothEndsOfTheScale(int value) {
		NewReview review = aReview().withRating(Criterion.ACCESS, String.valueOf(value)).build();

		assertThat(review.ratings()).containsEntry(Criterion.ACCESS, value);
	}

	@ParameterizedTest
	@EnumSource(mode = Mode.EXCLUDE, names = "REDUCED_MOBILITY")
	@DisplayName("Given a mandatory criterion without rating, when the review is checked, then the rating is required")
	void requiresEveryMandatoryCriterion(Criterion criterion) {
		FieldError expected = new FieldError("ratings." + criterion, "required");

		assertThat(errorsOf(aReview().withoutRating(criterion))).containsExactly(expected);
		assertThat(errorsOf(aReview().withRating(criterion, null))).containsExactly(expected);
	}

	@Test
	@DisplayName("Given no rating at all, when the review is checked, then the five mandatory ones are required")
	void requiresRatings() {
		assertThat(errorsOf(aReview().withoutRatings())).extracting(FieldError::field)
			.containsExactly("ratings.ATMOSPHERE", "ratings.CATERING", "ratings.ACCESS", "ratings.COMFORT",
					"ratings.VALUE_FOR_MONEY");
	}

	@Test
	@DisplayName("Given an author who cannot rate accessibility, when the review is checked, then it is accepted")
	void acceptsAReviewWithoutAccessibilityRating() {
		assertThat(aReview().withoutRating(Criterion.REDUCED_MOBILITY).build().ratings()).hasSize(5)
			.doesNotContainKey(Criterion.REDUCED_MOBILITY);
		assertThat(aReview().withRating(Criterion.REDUCED_MOBILITY, null).build().ratings()).hasSize(5);
	}

	@Test
	@DisplayName("Given a visit in the future, when the review is checked, then the date is refused")
	void refusesAVisitInTheFuture() {
		assertThat(errorsOf(aReview().withVisitedOn(TODAY.plusDays(1))))
			.containsExactly(new FieldError("visitedOn", "future"));
		assertThat(aReview().withVisitedOn(TODAY).build().visitedOn()).isEqualTo(TODAY);
	}

	@Test
	@DisplayName("Given a visit before 2000 or without date, when the review is checked, then the date is refused")
	void refusesAVisitTooOldOrWithoutDate() {
		assertThat(errorsOf(aReview().withVisitedOn(LocalDate.of(1999, 12, 31))))
			.containsExactly(new FieldError("visitedOn", "too-old"));
		assertThat(errorsOf(aReview().withVisitedOn(null))).containsExactly(new FieldError("visitedOn", "required"));
		assertThat(aReview().withVisitedOn(LocalDate.of(2000, 1, 1)).build()).isNotNull();
	}

	@Test
	@DisplayName("Given several expense items, when the review is checked, then they add up and a negative one is refused")
	void addsUpTheCostsAndRefusesANegativeAmount() {
		NewReview review = aReview().withCosts(amounts("60.50", "22")).build();

		assertThat(review.totalCost()).isEqualByComparingTo("82.50");
		assertThat(errorsOf(aReview().withCost(CostType.FOOD, "-1")))
			.containsExactly(new FieldError("costs.FOOD", "negative"));
	}

	@Test
	@DisplayName("Given an amount above 10,000 euros, when the review is checked, then it is refused without delay")
	void refusesAnExcessiveAmount() {
		assertThat(aReview().withCost(CostType.OTHER, "10000").build().costs()).containsKey(CostType.OTHER);
		for (String amount : List.of("10000.01", "1E+1000000")) {
			Assertions.assertTimeoutPreemptively(Duration.ofSeconds(1),
					() -> assertThat(errorsOf(aReview().withCost(CostType.OTHER, amount)))
						.containsExactly(new FieldError("costs.OTHER", "too-high")));
		}
	}

	@Test
	@DisplayName("Given an amount more precise than a cent, when the review is checked, then it is refused")
	void refusesFractionsOfACent() {
		assertThat(errorsOf(aReview().withCost(CostType.FOOD, "1.234")))
			.containsExactly(new FieldError("costs.FOOD", "invalid"));
		Assertions.assertTimeoutPreemptively(Duration.ofSeconds(1),
				() -> assertThat(errorsOf(aReview().withCost(CostType.FOOD, "1E-1000000")))
					.containsExactly(new FieldError("costs.FOOD", "invalid")));
		assertThat(aReview().withCost(CostType.FOOD, "12.500").build().costs().get(CostType.FOOD))
			.isEqualByComparingTo("12.5");
	}

	@Test
	@DisplayName("Given no expense item, when the review is checked, then one is required, even if it is 0")
	void requiresAtLeastOneExpenseItem() {
		Map<CostType, BigDecimal> onlyNull = new EnumMap<>(CostType.class);
		onlyNull.put(CostType.FOOD, null);
		FieldError required = new FieldError("costs", "required");

		assertThat(errorsOf(aReview().withCosts(null))).containsExactly(required);
		assertThat(errorsOf(aReview().withCosts(Map.of()))).containsExactly(required);
		assertThat(errorsOf(aReview().withCosts(onlyNull))).containsExactly(required);
		assertThat(aReview().withCosts(Map.of(CostType.TICKET, BigDecimal.ZERO)).build().totalCost()).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = { "0E-20000", "0E+20000", "12.50000", "1E+1" })
	@DisplayName("Given an amount written in an unusual way, when the review is checked, then it is kept in cents")
	void keepsAmountsInCents(String amount) {
		assertThat(aReview().withCost(CostType.FOOD, amount).build().costs().get(CostType.FOOD).scale()).isEqualTo(2);
	}

	@Test
	@DisplayName("Given texts with stray spaces, when the review is checked, then they are cleaned and blanks dropped")
	void cleansTheTexts() {
		NewReview review = aReview().withComment("  Belle\r\nambiance\t! \n").withDepartureCity("   ").build();

		assertThat(review.comment()).isEqualTo("Belle\nambiance\t!");
		assertThat(review.departureCity()).isNull();
	}

	@Test
	@DisplayName("Given texts at their longest, when the review is checked, then one more character is refused")
	void limitsTheLengthOfTexts() {
		assertThat(aReview().withComment("a".repeat(2000)).withDepartureCity("b".repeat(100)).build()).isNotNull();
		assertThat(errorsOf(aReview().withComment("a".repeat(2001)).withDepartureCity("b".repeat(101))))
			.containsExactly(new FieldError("departureCity", "too-long"), new FieldError("comment", "too-long"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "a\u0000b", "a\uD83D", "\uDE00b", "a\u0007b" })
	@DisplayName("Given characters that cannot be stored, when the review is checked, then the text is refused")
	void refusesCharactersThatCannotBeStored(String text) {
		assertThat(errorsOf(aReview().withComment(text).withDepartureCity(text)))
			.containsExactly(new FieldError("departureCity", "invalid"), new FieldError("comment", "invalid"));
	}

	@Test
	@DisplayName("Given a comment with an emoji, when the review is checked, then it is kept as it is")
	void keepsEmojis() {
		assertThat(aReview().withComment("Top 🏟️").build().comment()).isEqualTo("Top 🏟️");
	}

	@Test
	@DisplayName("Given a review without identifier, when it is checked, then the identifier is required")
	void requiresAnIdentifier() {
		assertThat(errorsOf(aReview().withId(null))).containsExactly(new FieldError("id", "required"));
	}

	@Test
	@DisplayName("Given several mistakes, when the review is checked, then they are all reported at once")
	void reportsEveryErrorAtOnce() {
		NewReviewBuilder review = aReview().withVisitedOn(null)
			.withRating(Criterion.ATMOSPHERE, "9")
			.withCost(CostType.TRANSPORT, "-3");

		assertThat(errorsOf(review)).containsExactly(new FieldError("visitedOn", "required"),
				new FieldError("costs.TRANSPORT", "negative"), new FieldError("ratings.ATMOSPHERE", "invalid"));
	}

	private static List<FieldError> errorsOf(NewReviewBuilder review) {
		InvalidReviewException refusal = catchThrowableOfType(InvalidReviewException.class, review::build);
		assertThat(refusal).as("refusal").isNotNull();
		return refusal.errors();
	}

	private static Map<CostType, BigDecimal> amounts(String transport, String food) {
		return Map.of(CostType.TRANSPORT, new BigDecimal(transport), CostType.FOOD, new BigDecimal(food));
	}

	@Test
	void requiresADescriptionOrDecorative() {
		assertThat(aReview().withPhoto(" Tribune visiteurs ").withPhoto("ignorée", true).build().photos())
			.containsExactly(new NewReview.Caption("Tribune visiteurs"), new NewReview.Caption(null));
		assertThatExceptionOfType(InvalidReviewException.class)
			.isThrownBy(() -> aReview().withPhoto("Tribune").withPhoto("  ", false).build())
			.satisfies(refused -> assertThat(refused.errors()).containsExactly(new FieldError("photos.1", "required")));
	}

	@Test
	void limitsDescriptions() {
		assertThat(aReview().withPhoto("a".repeat(150)).build().photos()).hasSize(1);
		assertThatExceptionOfType(InvalidReviewException.class)
			.isThrownBy(() -> aReview().withPhoto("a".repeat(151)).build())
			.satisfies(refused -> assertThat(refused.errors()).containsExactly(new FieldError("photos.0", "too-long")));
	}

	@Test
	void refusesMoreThanThreePhotos() {
		assertThatExceptionOfType(InvalidReviewException.class)
			.isThrownBy(() -> aReview().withPhoto("1").withPhoto("2").withPhoto("3").withPhoto("4").build())
			.satisfies(refused -> assertThat(refused.errors()).containsExactly(new FieldError("photos", "too-many")));
	}

}
