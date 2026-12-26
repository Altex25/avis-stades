package fr.nomadesduballon.avisstades.statistics;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import fr.nomadesduballon.avisstades.reviews.ReviewDeleted;
import fr.nomadesduballon.avisstades.reviews.ReviewHidden;
import fr.nomadesduballon.avisstades.reviews.ReviewPublished;

/**
 * Keeps the averages up to date: as soon as a review appears or disappears, and for every stadium at startup and
 * each night, because an event whose handling failed is not sent again.
 */
@Component
class StatisticsRefresh {

	private final StadiumStatistics statistics;

	StatisticsRefresh(StadiumStatistics statistics) {
		this.statistics = statistics;
	}

	@ApplicationModuleListener
	void on(ReviewPublished event) {
		statistics.recompute(event.stadiumId());
	}

	@ApplicationModuleListener
	void on(ReviewHidden event) {
		statistics.recompute(event.stadiumId());
	}

	@ApplicationModuleListener
	void on(ReviewDeleted event) {
		statistics.recompute(event.stadiumId());
	}

	/**
	 * Catches up in the background, without delaying the first requests.
	 */
	@Async
	@EventListener(ApplicationReadyEvent.class)
	void catchUpAtStartup() {
		statistics.recomputeAll();
	}

	@Scheduled(cron = "${app.statistics.cron:0 0 4 * * *}")
	void catchUpEachNight() {
		statistics.recomputeAll();
	}

}
