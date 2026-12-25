package fr.nomadesduballon.avisstades.statistics;

import java.math.BigDecimal;
import java.util.List;

import fr.nomadesduballon.avisstades.reviews.CostType;
import fr.nomadesduballon.avisstades.reviews.Criterion;

/**
 * Averages of the published reviews of a stadium, rounded for display.
 *
 * @param reviewCount number of published reviews
 * @param rating average rating to one decimal, or null when no review rates anything
 * @param ratings every criterion, in display order
 * @param costs average cost of a trip, or null when no review gives any
 */
record StadiumFigures(int reviewCount, BigDecimal rating, List<CriterionAverage> ratings, Costs costs) {

	/**
	 * Average of a criterion to one decimal, or null when no review rates it.
	 *
	 * @param count number of reviews that rate it
	 */
	record CriterionAverage(Criterion criterion, BigDecimal average, int count) {
	}

	/**
	 * Average cost of a trip, to the euro.
	 *
	 * @param reviewCount number of reviews that give at least one expense
	 * @param total average total; the rounded items may not add up to it
	 * @param items every expense item, in display order
	 */
	record Costs(int reviewCount, BigDecimal total, List<CostAverage> items) {
	}

	/**
	 * Average of an expense item, to the euro.
	 */
	record CostAverage(CostType type, BigDecimal average) {
	}

}
