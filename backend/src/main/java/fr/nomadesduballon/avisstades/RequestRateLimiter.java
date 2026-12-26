package fr.nomadesduballon.avisstades;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * In-memory sliding-window limiter keyed by client, recipient or account, for every module. It suits a single
 * application instance and starts empty after each restart (ADR 0007).
 */
public class RequestRateLimiter {

	private final Clock clock;

	private final Duration window;

	private final int maximumPerKey;

	private final Map<String, Deque<Instant>> attemptsByKey = new HashMap<>();

	public RequestRateLimiter(Clock clock, Duration window, int maximumPerKey) {
		this.clock = clock;
		this.window = window;
		this.maximumPerKey = maximumPerKey;
	}

	/**
	 * Records an attempt for the given key and tells whether it stays within the limit; a refused attempt is
	 * neither counted nor stored.
	 */
	public synchronized boolean tryAcquire(String key) {
		Instant now = clock.instant();
		Instant start = now.minus(window);
		attemptsByKey.values().removeIf(attempts -> {
			while (!attempts.isEmpty() && !attempts.peekFirst().isAfter(start)) {
				attempts.removeFirst();
			}
			return attempts.isEmpty();
		});
		Deque<Instant> attempts = attemptsByKey.get(key);
		if (attempts != null && attempts.size() >= maximumPerKey) {
			return false;
		}
		attemptsByKey.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(now);
		return true;
	}

	synchronized int trackedKeys() {
		return attemptsByKey.size();
	}

}
