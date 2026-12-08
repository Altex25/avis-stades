package fr.nomadesduballon.avisstades.users;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * In-memory slowdown of sign-in attempts after repeated failures, on three levels: an address and client pair waits
 * longer after each failure beyond the free ones, an address failing too often from any client waits for its hourly
 * window to free up, and so does a client failing too often on any addresses. Each attempt is counted as a failure
 * before its password is checked, and given back once the password is proved, so that concurrent attempts cannot
 * slip past the limits. The levels count addresses whether or not they have an account, and start empty after each
 * restart (ADR 0008).
 */
class LoginThrottle {

	static final int FREE_FAILURES = 5;

	static final Duration FIRST_DELAY = Duration.ofSeconds(30);

	static final Duration MAX_DELAY = Duration.ofMinutes(15);

	static final int FAILURES_PER_ADDRESS_PER_HOUR = 20;

	static final int FAILURES_PER_CLIENT_PER_QUARTER_HOUR = 100;

	static final int MAX_TRACKED_KEYS = 10_000;

	private static final Duration ADDRESS_WINDOW = Duration.ofHours(1);

	private static final Duration CLIENT_WINDOW = Duration.ofMinutes(15);

	private static final Duration COUPLE_MEMORY = Duration.ofHours(24);

	private final Clock clock;

	private final Map<Couple, Failures> couples = new HashMap<>();

	private final Map<String, Deque<Instant>> addresses = new HashMap<>();

	private final Map<String, Deque<Instant>> clients = new HashMap<>();

	LoginThrottle(Clock clock) {
		this.clock = clock;
	}

	/**
	 * Key under which a client is counted: an IPv6 address stands for its /64 network, which a single subscriber
	 * usually holds whole; any other address is kept as it is.
	 */
	static String clientKey(String remoteAddress) {
		if (remoteAddress.indexOf(':') < 0) {
			return remoteAddress;
		}
		try {
			InetAddress address = InetAddress.ofLiteral(remoteAddress);
			if (!(address instanceof Inet6Address)) {
				return address.getHostAddress();
			}
			byte[] bytes = address.getAddress();
			return "%x:%x:%x:%x::/64".formatted(group(bytes, 0), group(bytes, 2), group(bytes, 4), group(bytes, 6));
		}
		catch (IllegalArgumentException exception) {
			return remoteAddress;
		}
	}

	/**
	 * Lets an attempt of the given address and client through, counting it as a failure until
	 * {@link #recordSuccess(String, String)} gives it back, or tells how long they must still wait without counting
	 * anything.
	 */
	synchronized Optional<Duration> begin(String addressKey, String client) {
		Optional<Duration> wait = waitBefore(addressKey, client);
		if (wait.isEmpty()) {
			recordFailure(addressKey, client, clock.instant());
		}
		return wait;
	}

	/**
	 * Tells how long the given address and client must still wait before their next attempt, or nothing if the
	 * attempt is allowed now.
	 */
	synchronized Optional<Duration> waitBefore(String addressKey, String client) {
		Instant now = clock.instant();
		forgetExpired(now);
		Instant until = now;
		Failures failures = couples.get(new Couple(addressKey, client));
		if (failures != null && failures.count() >= FREE_FAILURES) {
			until = later(until, failures.last().plus(delayAfter(failures.count())));
		}
		until = later(until, windowEnd(addresses.get(addressKey), FAILURES_PER_ADDRESS_PER_HOUR, ADDRESS_WINDOW));
		until = later(until, windowEnd(clients.get(client), FAILURES_PER_CLIENT_PER_QUARTER_HOUR, CLIENT_WINDOW));
		return until.isAfter(now) ? Optional.of(Duration.between(now, until)) : Optional.empty();
	}

	/**
	 * Clears the consecutive failures of the given address and client once its password has been proved, and gives
	 * back the attempt counted by {@link #begin(String, String)} for the address and for the client.
	 */
	synchronized void recordSuccess(String addressKey, String client) {
		couples.remove(new Couple(addressKey, client));
		giveBack(addresses, addressKey);
		giveBack(clients, client);
	}

	synchronized int trackedKeys() {
		forgetExpired(clock.instant());
		return couples.size();
	}

	private void recordFailure(String addressKey, String client, Instant now) {
		Couple couple = new Couple(addressKey, client);
		couples.merge(couple, new Failures(1, now), (previous, first) -> new Failures(previous.count() + 1, now));
		if (couples.size() > MAX_TRACKED_KEYS) {
			evict(couples, couple, failures -> failures.count() < FREE_FAILURES, Failures::last);
		}
		addresses.computeIfAbsent(addressKey, key -> new ArrayDeque<>()).addLast(now);
		if (addresses.size() > MAX_TRACKED_KEYS) {
			evict(addresses, addressKey, window -> window.size() < FAILURES_PER_ADDRESS_PER_HOUR, Deque::peekLast);
		}
		clients.computeIfAbsent(client, key -> new ArrayDeque<>()).addLast(now);
		if (clients.size() > MAX_TRACKED_KEYS) {
			evict(clients, client, window -> window.size() < FAILURES_PER_CLIENT_PER_QUARTER_HOUR, Deque::peekLast);
		}
	}

	private void forgetExpired(Instant now) {
		Instant coupleLimit = now.minus(COUPLE_MEMORY);
		couples.values().removeIf(failures -> !failures.last().isAfter(coupleLimit));
		forgetExpired(addresses, now.minus(ADDRESS_WINDOW));
		forgetExpired(clients, now.minus(CLIENT_WINDOW));
	}

	private static void forgetExpired(Map<String, Deque<Instant>> windows, Instant limit) {
		windows.values().removeIf(failures -> {
			while (!failures.isEmpty() && !failures.peekFirst().isAfter(limit)) {
				failures.removeFirst();
			}
			return failures.isEmpty();
		});
	}

	/**
	 * Removes the key least worth keeping, other than the one just counted: one not slowed down yet if any, the
	 * oldest first.
	 */
	private static <K, V> void evict(Map<K, V> map, K counted, Predicate<V> free, Function<V, Instant> last) {
		map.entrySet()
			.stream()
			.filter(entry -> !entry.getKey().equals(counted))
			.min(Comparator.comparing((Map.Entry<K, V> entry) -> !free.test(entry.getValue()))
				.thenComparing(entry -> last.apply(entry.getValue())))
			.map(Map.Entry::getKey)
			.ifPresent(map::remove);
	}

	private static void giveBack(Map<String, Deque<Instant>> windows, String key) {
		Deque<Instant> window = windows.get(key);
		if (window != null) {
			window.pollLast();
			if (window.isEmpty()) {
				windows.remove(key);
			}
		}
	}

	private static Instant windowEnd(Deque<Instant> window, int limit, Duration length) {
		return window != null && window.size() >= limit ? window.peekFirst().plus(length) : Instant.MIN;
	}

	private static Duration delayAfter(int failures) {
		int doublings = failures - FREE_FAILURES;
		if (doublings >= 10) {
			return MAX_DELAY;
		}
		Duration delay = FIRST_DELAY.multipliedBy(1L << doublings);
		return delay.compareTo(MAX_DELAY) > 0 ? MAX_DELAY : delay;
	}

	private static int group(byte[] bytes, int index) {
		return (bytes[index] & 0xff) << 8 | bytes[index + 1] & 0xff;
	}

	private static Instant later(Instant first, Instant second) {
		return first.isAfter(second) ? first : second;
	}

	private record Couple(String addressKey, String client) {
	}

	private record Failures(int count, Instant last) {
	}

}
