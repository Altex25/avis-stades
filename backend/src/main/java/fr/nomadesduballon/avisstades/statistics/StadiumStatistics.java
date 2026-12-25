package fr.nomadesduballon.avisstades.statistics;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import fr.nomadesduballon.avisstades.reviews.CostType;
import fr.nomadesduballon.avisstades.reviews.Criterion;
import fr.nomadesduballon.avisstades.reviews.ReviewFigures;
import fr.nomadesduballon.avisstades.reviews.ReviewFigures.Figures;

/**
 * Averages of each stadium, computed in advance from its published reviews and stored without display rounding.
 * A stadium is always computed as a whole, so that a repeated or lost event never leaves a lasting error.
 */
@Repository
class StadiumStatistics {

	private static final Logger LOGGER = LoggerFactory.getLogger(StadiumStatistics.class);

	private static final int STORED_DECIMALS = 10;

	private final JdbcClient jdbc;

	private final ReviewFigures reviews;

	private final TransactionTemplate transaction;

	StadiumStatistics(JdbcClient jdbc, ReviewFigures reviews, PlatformTransactionManager transactionManager) {
		this.jdbc = jdbc;
		this.reviews = reviews;
		this.transaction = new TransactionTemplate(transactionManager);
	}

	/**
	 * Computes the averages of a stadium again. The stadium is locked before its reviews are read, so that the last
	 * computation to finish is also the last to have read; a stadium without published review keeps no average.
	 */
	void recompute(UUID stadiumId) {
		transaction.executeWithoutResult(status -> {
			jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:stadium, 0))")
				.param("stadium", stadiumId.toString())
				.query((line, index) -> true)
				.single();
			List<Figures> published = reviews.publishedFor(stadiumId);
			jdbc.sql("DELETE FROM stadium_statistics WHERE stadium_id = :stadium").param("stadium", stadiumId).update();
			if (!published.isEmpty()) {
				store(stadiumId, published);
			}
		});
	}

	/**
	 * Computes every stadium that has published reviews or stored averages, each in its own transaction. A failure is
	 * logged and does not stop the others.
	 */
	void recomputeAll() {
		Set<UUID> stadiums = new HashSet<>(reviews.reviewedStadiums());
		stadiums.addAll(jdbc.sql("SELECT stadium_id FROM stadium_statistics").query(UUID.class).list());
		int failures = 0;
		for (UUID stadium : stadiums) {
			try {
				recompute(stadium);
			}
			catch (RuntimeException ex) {
				failures++;
				LOGGER.error("Averages of stadium {} could not be computed", stadium, ex);
			}
		}
		LOGGER.info("Averages computed for {} stadiums, {} failures", stadiums.size() - failures, failures);
	}

	/**
	 * Reads the stored averages, rounded for display and all from the same computation; an unknown stadium reads as
	 * one without review.
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	StadiumFigures read(UUID stadiumId) {
		Map<Criterion, StadiumFigures.CriterionAverage> ratings = new EnumMap<>(Criterion.class);
		jdbc.sql("SELECT criterion, average, rating_count FROM stadium_criterion_average WHERE stadium_id = :stadium")
			.param("stadium", stadiumId)
			.query(line -> {
				Criterion criterion = Criterion.valueOf(line.getString("criterion"));
				ratings.put(criterion, new StadiumFigures.CriterionAverage(criterion,
						rounded(line.getBigDecimal("average"), 1), line.getInt("rating_count")));
			});
		Map<CostType, BigDecimal> costs = new EnumMap<>(CostType.class);
		jdbc.sql("SELECT type, average FROM stadium_cost_average WHERE stadium_id = :stadium")
			.param("stadium", stadiumId)
			.query(line -> {
				costs.put(CostType.valueOf(line.getString("type")), rounded(line.getBigDecimal("average"), 0));
			});
		List<StadiumFigures.CriterionAverage> everyRating = Arrays.stream(Criterion.values())
			.map(criterion -> ratings.getOrDefault(criterion,
					new StadiumFigures.CriterionAverage(criterion, null, 0)))
			.toList();
		List<StadiumFigures.CostAverage> everyCost = Arrays.stream(CostType.values())
			.map(type -> new StadiumFigures.CostAverage(type, costs.getOrDefault(type, BigDecimal.ZERO)))
			.toList();
		return jdbc
			.sql("SELECT review_count, rating, cost_count, total_cost FROM stadium_statistics WHERE stadium_id = :stadium")
			.param("stadium", stadiumId)
			.query((line, index) -> new StadiumFigures(line.getInt("review_count"),
					rounded(line.getBigDecimal("rating"), 1), everyRating,
					line.getInt("cost_count") == 0 ? null : new StadiumFigures.Costs(line.getInt("cost_count"),
							rounded(line.getBigDecimal("total_cost"), 0), everyCost)))
			.optional()
			.orElseGet(() -> new StadiumFigures(0, null, everyRating, null));
	}

	private void store(UUID stadiumId, List<Figures> published) {
		List<BigDecimal> ratings = published.stream().map(Figures::rating).filter(Objects::nonNull).toList();
		List<Figures> priced = published.stream().filter(review -> !review.costs().isEmpty()).toList();
		jdbc.sql("INSERT INTO stadium_statistics VALUES (:stadium, :reviews, :rating, :priced, :total)")
			.param("stadium", stadiumId)
			.param("reviews", published.size())
			.param("rating", average(ratings))
			.param("priced", priced.size())
			.param("total", average(priced.stream().map(Figures::totalCost).toList()))
			.update();
		for (Criterion criterion : Criterion.values()) {
			List<BigDecimal> values = published.stream()
				.map(review -> review.ratings().get(criterion))
				.filter(Objects::nonNull)
				.map(BigDecimal::valueOf)
				.toList();
			if (!values.isEmpty()) {
				jdbc.sql("INSERT INTO stadium_criterion_average VALUES (:stadium, :criterion, :average, :count)")
					.param("stadium", stadiumId)
					.param("criterion", criterion.name())
					.param("average", average(values))
					.param("count", values.size())
					.update();
			}
		}
		if (!priced.isEmpty()) {
			for (CostType type : CostType.values()) {
				jdbc.sql("INSERT INTO stadium_cost_average VALUES (:stadium, :type, :average)")
					.param("stadium", stadiumId)
					.param("type", type.name())
					.param("average", average(priced.stream()
						.map(review -> review.costs().getOrDefault(type, BigDecimal.ZERO))
						.toList()))
					.update();
			}
		}
	}

	private static BigDecimal average(List<BigDecimal> values) {
		if (values.isEmpty()) {
			return null;
		}
		return values.stream()
			.reduce(BigDecimal.ZERO, BigDecimal::add)
			.divide(BigDecimal.valueOf(values.size()), STORED_DECIMALS, RoundingMode.HALF_UP);
	}

	private static BigDecimal rounded(BigDecimal value, int decimals) {
		return value == null ? null : value.setScale(decimals, RoundingMode.HALF_UP);
	}

}
