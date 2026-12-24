package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import fr.nomadesduballon.avisstades.MutableClock;

class RequestRateLimiterTests {

	private final MutableClock clock = new MutableClock(Instant.parse("2026-12-07T10:00:00Z"));

	private final RequestRateLimiter limiter = new RequestRateLimiter(clock, Duration.ofHours(1), 2);

	@Test
	void refusesAKeyOverItsLimitWithoutAffectingOthers() {
		assertThat(limiter.tryAcquire("a")).isTrue();
		assertThat(limiter.tryAcquire("a")).isTrue();
		assertThat(limiter.tryAcquire("a")).isFalse();
		assertThat(limiter.tryAcquire("b")).isTrue();
	}

	@Test
	void acceptsTheKeyAgainOnceTheWindowHasPassed() {
		limiter.tryAcquire("a");
		limiter.tryAcquire("a");

		clock.advance(Duration.ofMinutes(59));
		assertThat(limiter.tryAcquire("a")).isFalse();

		clock.advance(Duration.ofMinutes(1));
		assertThat(limiter.tryAcquire("a")).isTrue();
	}

	@Test
	void forgetsKeysWhoseAttemptsHaveExpired() {
		limiter.tryAcquire("a");
		limiter.tryAcquire("b");

		clock.advance(Duration.ofHours(1));
		limiter.tryAcquire("c");

		assertThat(limiter.trackedKeys()).isEqualTo(1);
	}

}
