package fr.nomadesduballon.avisstades.reviews;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Builds a review as an author would send it: valid unless a test changes one of its fields.
 */
class NewReviewBuilder {

	static final LocalDate TODAY = LocalDate.of(2026, 12, 25);

	private UUID id = UUID.randomUUID();

	private LocalDate visitedOn = LocalDate.of(2026, 12, 20);

	private Map<Criterion, BigDecimal> ratings = new EnumMap<>(Criterion.class);

	private Map<CostType, BigDecimal> costs = new EnumMap<>(CostType.class);

	private TransportMode transport;

	private String departureCity;

	private String comment;

	private final List<PhotoSubmission> photos = new ArrayList<>();

	private NewReviewBuilder() {
		for (Criterion criterion : Criterion.values()) {
			ratings.put(criterion, new BigDecimal(4));
		}
		costs.put(CostType.TICKET, new BigDecimal(30));
	}

	static NewReviewBuilder aReview() {
		return new NewReviewBuilder();
	}

	NewReviewBuilder withId(UUID value) {
		this.id = value;
		return this;
	}

	NewReviewBuilder withVisitedOn(LocalDate date) {
		this.visitedOn = date;
		return this;
	}

	NewReviewBuilder withRating(Criterion criterion, String value) {
		ratings.put(criterion, value == null ? null : new BigDecimal(value));
		return this;
	}

	NewReviewBuilder withoutRating(Criterion criterion) {
		ratings.remove(criterion);
		return this;
	}

	NewReviewBuilder withoutRatings() {
		this.ratings = null;
		return this;
	}

	NewReviewBuilder withCost(CostType type, String amount) {
		costs.put(type, amount == null ? null : new BigDecimal(amount));
		return this;
	}

	NewReviewBuilder withCosts(Map<CostType, BigDecimal> values) {
		this.costs = values;
		return this;
	}

	NewReviewBuilder withTransport(TransportMode mode) {
		this.transport = mode;
		return this;
	}

	NewReviewBuilder withDepartureCity(String city) {
		this.departureCity = city;
		return this;
	}

	NewReviewBuilder withComment(String text) {
		this.comment = text;
		return this;
	}

	/**
	 * Adds a photo, decorative when its description is null.
	 */
	NewReviewBuilder withPhoto(String description) {
		return withPhoto(description, description == null);
	}

	NewReviewBuilder withPhoto(String description, boolean decorative) {
		photos.add(new PhotoSubmission(description, decorative));
		return this;
	}

	ReviewSubmission submission() {
		return new ReviewSubmission(id, visitedOn, ratings, costs, transport, departureCity, comment, photos);
	}

	NewReview build() {
		return NewReview.from(submission(), TODAY);
	}

}
