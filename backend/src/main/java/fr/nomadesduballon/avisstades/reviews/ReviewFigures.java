package fr.nomadesduballon.avisstades.reviews;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Figures of the published reviews, for the modules that aggregate them. Hidden reviews are never part of them.
 */
public interface ReviewFigures {

	/**
	 * Figures of each published review of a stadium, all read at the same instant.
	 */
	List<Figures> publishedFor(UUID stadiumId);

	/**
	 * Stadiums that have at least one published review.
	 */
	Set<UUID> reviewedStadiums();

	/**
	 * Ratings and costs of one review; what its author left out is absent.
	 *
	 * @param ratings value from 1 to 5 of each rated criterion
	 * @param costs amount in euros of each expense item filled in
	 */
	record Figures(Map<Criterion, Integer> ratings, Map<CostType, BigDecimal> costs) {

		/**
		 * Average of the rated criteria, not rounded for display, or null when none is rated.
		 */
		public BigDecimal rating() {
			if (ratings.isEmpty()) {
				return null;
			}
			int sum = ratings.values().stream().mapToInt(Integer::intValue).sum();
			return BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(ratings.size()), MathContext.DECIMAL64);
		}

		/**
		 * Sum of the expense items, or null when none is filled in.
		 */
		public BigDecimal totalCost() {
			return costs.values().stream().reduce(BigDecimal::add).orElse(null);
		}

	}

}
