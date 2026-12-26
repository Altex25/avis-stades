package fr.nomadesduballon.avisstades.reviews;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import fr.nomadesduballon.avisstades.PlainText;
import fr.nomadesduballon.avisstades.reviews.InvalidReviewException.FieldError;

/**
 * Review that follows every rule and can be saved. Only {@link #from} creates one from what an author sends.
 *
 * @param id identifier created by the author's device
 * @param visitedOn day of the visit, from 2000 to today
 * @param ratings value from 1 to 5 of each rated criterion, in display order
 * @param costs amount in euros of each expense item filled in, in display order, at least one
 * @param transport main means of transport, or null
 * @param departureCity where the trip started, or null; never made public
 * @param comment plain text, or null
 * @param photos what each photo shows, three at most
 */
record NewReview(UUID id, LocalDate visitedOn, Map<Criterion, Integer> ratings, Map<CostType, BigDecimal> costs,
		TransportMode transport, String departureCity, String comment, List<Caption> photos) {

	private static final LocalDate EARLIEST_VISIT = LocalDate.of(2000, 1, 1);

	private static final BigDecimal HIGHEST_AMOUNT = new BigDecimal(10_000);

	private static final BigDecimal LOWEST_RATING = BigDecimal.ONE;

	private static final BigDecimal HIGHEST_RATING = new BigDecimal(5);

	private static final int LONGEST_COMMENT = 2000;

	private static final int LONGEST_CITY = 100;

	private static final int MOST_PHOTOS = 3;

	private static final int LONGEST_DESCRIPTION = 150;

	/**
	 * Checks what an author sends.
	 * @param today current day where the association lives
	 * @throws InvalidReviewException with every invalid field
	 */
	static NewReview from(ReviewSubmission submission, LocalDate today) {
		List<FieldError> errors = new ArrayList<>();
		if (submission.id() == null) {
			errors.add(new FieldError("id", "required"));
		}
		checkVisit(submission.visitedOn(), today, errors);
		String city = text("departureCity", submission.departureCity(), LONGEST_CITY, errors);
		Map<CostType, BigDecimal> costs = costs(submission.costs(), errors);
		Map<Criterion, Integer> ratings = ratings(submission.ratings(), errors);
		String comment = text("comment", submission.comment(), LONGEST_COMMENT, errors);
		List<Caption> photos = photos(submission.photos(), errors);
		if (!errors.isEmpty()) {
			throw new InvalidReviewException(errors);
		}
		return new NewReview(submission.id(), submission.visitedOn(), ratings, costs, submission.transport(), city,
				comment, photos);
	}

	/**
	 * Sum of the expense items.
	 */
	BigDecimal totalCost() {
		return costs.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	private static void checkVisit(LocalDate visitedOn, LocalDate today, List<FieldError> errors) {
		if (visitedOn == null) {
			errors.add(new FieldError("visitedOn", "required"));
		}
		else if (visitedOn.isAfter(today)) {
			errors.add(new FieldError("visitedOn", "future"));
		}
		else if (visitedOn.isBefore(EARLIEST_VISIT)) {
			errors.add(new FieldError("visitedOn", "too-old"));
		}
	}

	private static Map<Criterion, Integer> ratings(Map<Criterion, BigDecimal> given, List<FieldError> errors) {
		Map<Criterion, Integer> ratings = new EnumMap<>(Criterion.class);
		for (Criterion criterion : Criterion.values()) {
			BigDecimal value = given == null ? null : given.get(criterion);
			if (value == null) {
				if (criterion != Criterion.REDUCED_MOBILITY) {
					errors.add(new FieldError("ratings." + criterion, "required"));
				}
			}
			else if (value.compareTo(LOWEST_RATING) < 0 || value.compareTo(HIGHEST_RATING) > 0 || hasMoreDecimals(value, 0)) {
				errors.add(new FieldError("ratings." + criterion, "invalid"));
			}
			else {
				ratings.put(criterion, value.intValue());
			}
		}
		return Collections.unmodifiableMap(ratings);
	}

	private static Map<CostType, BigDecimal> costs(Map<CostType, BigDecimal> given, List<FieldError> errors) {
		Map<CostType, BigDecimal> costs = new EnumMap<>(CostType.class);
		boolean anyGiven = false;
		for (CostType type : CostType.values()) {
			BigDecimal amount = given == null ? null : given.get(type);
			if (amount == null) {
				continue;
			}
			anyGiven = true;
			String refusal = refusalOf(amount);
			if (refusal == null) {
				costs.put(type, amount.setScale(2, RoundingMode.UNNECESSARY));
			}
			else {
				errors.add(new FieldError("costs." + type, refusal));
			}
		}
		if (!anyGiven) {
			errors.add(new FieldError("costs", "required"));
		}
		return Collections.unmodifiableMap(costs);
	}

	private static List<Caption> photos(List<PhotoSubmission> given, List<FieldError> errors) {
		if (given == null) {
			return List.of();
		}
		if (given.size() > MOST_PHOTOS) {
			errors.add(new FieldError("photos", "too-many"));
			return List.of();
		}
		List<Caption> captions = new ArrayList<>();
		for (int position = 0; position < given.size(); position++) {
			PhotoSubmission photo = given.get(position);
			String field = "photos." + position;
			boolean decorative = photo != null && Boolean.TRUE.equals(photo.decorative());
			String description = photo == null || decorative ? null
					: text(field, photo.description(), LONGEST_DESCRIPTION, errors);
			if (description == null && !decorative) {
				errors.add(new FieldError(field, "required"));
			}
			captions.add(new Caption(description));
		}
		return List.copyOf(captions);
	}

	private static String refusalOf(BigDecimal amount) {
		if (amount.signum() < 0) {
			return "negative";
		}
		if (amount.compareTo(HIGHEST_AMOUNT) > 0) {
			return "too-high";
		}
		return hasMoreDecimals(amount, 2) ? "invalid" : null;
	}

	private static boolean hasMoreDecimals(BigDecimal value, int decimals) {
		return value.stripTrailingZeros().scale() > decimals;
	}

	private static String text(String field, String given, int longest, List<FieldError> errors) {
		String cleaned = PlainText.clean(given);
		if (cleaned == null) {
			return null;
		}
		if (cleaned.length() > longest) {
			errors.add(new FieldError(field, "too-long"));
		}
		else if (!PlainText.isStorable(cleaned)) {
			errors.add(new FieldError(field, "invalid"));
		}
		return cleaned;
	}

	/**
	 * What a photo shows; a decorative photo has no description.
	 */
	record Caption(String description) {
	}

}
