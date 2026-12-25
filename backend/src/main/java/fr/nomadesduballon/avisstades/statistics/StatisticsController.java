package fr.nomadesduballon.avisstades.statistics;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public read access to the averages of a stadium. An unknown stadium simply has no review.
 */
@RestController
@RequestMapping("/api/stadiums/{stadiumId}/statistics")
class StatisticsController {

	private final StadiumStatistics statistics;

	StatisticsController(StadiumStatistics statistics) {
		this.statistics = statistics;
	}

	@GetMapping
	StadiumFigures figures(@PathVariable UUID stadiumId) {
		return statistics.read(stadiumId);
	}

}
