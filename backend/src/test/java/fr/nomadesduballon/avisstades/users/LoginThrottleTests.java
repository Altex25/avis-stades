package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import fr.nomadesduballon.avisstades.MutableClock;

class LoginThrottleTests {

	private static final String JULIEN = "julien";

	private static final String CLIENT = "10.0.0.1";

	private final MutableClock clock = new MutableClock(Instant.parse("2026-12-08T10:00:00Z"));

	private final LoginThrottle throttle = new LoginThrottle(clock);

	@Test
	void asksToWaitThirtySecondsAfterTheFifthFailure() {
		fail(JULIEN, CLIENT, 4);
		assertThat(throttle.waitBefore(JULIEN, CLIENT)).isEmpty();

		fail(JULIEN, CLIENT, 1);
		assertThat(throttle.waitBefore(JULIEN, CLIENT)).contains(Duration.ofSeconds(30));
	}

	@Test
	void doublesTheDelayAtEachNewFailureUpToFifteenMinutes() {
		fail(JULIEN, CLIENT, 5);
		assertThat(throttle.waitBefore(JULIEN, CLIENT)).contains(Duration.ofSeconds(30));

		failAfterWaiting(1);
		assertThat(throttle.waitBefore(JULIEN, CLIENT)).contains(Duration.ofSeconds(60));

		failAfterWaiting(1);
		assertThat(throttle.waitBefore(JULIEN, CLIENT)).contains(Duration.ofSeconds(120));

		failAfterWaiting(10);
		assertThat(throttle.waitBefore(JULIEN, CLIENT)).contains(Duration.ofMinutes(15));
	}

	@Test
	void letsTheNextAttemptThroughOnceTheDelayHasElapsed() {
		fail(JULIEN, CLIENT, 5);

		clock.advance(Duration.ofSeconds(29));
		assertThat(throttle.waitBefore(JULIEN, CLIENT)).contains(Duration.ofSeconds(1));

		clock.advance(Duration.ofSeconds(1));
		assertThat(throttle.waitBefore(JULIEN, CLIENT)).isEmpty();
	}

	@Test
	void resetsTheCouplesCounterOnSuccess() {
		fail(JULIEN, CLIENT, 5);
		clock.advance(Duration.ofSeconds(30));

		throttle.recordSuccess(JULIEN, CLIENT);
		assertThat(throttle.waitBefore(JULIEN, CLIENT)).isEmpty();

		fail(JULIEN, CLIENT, 4);
		assertThat(throttle.waitBefore(JULIEN, CLIENT)).isEmpty();
		fail(JULIEN, CLIENT, 1);
		assertThat(throttle.waitBefore(JULIEN, CLIENT)).contains(Duration.ofSeconds(30));
	}

	@Test
	void keepsOtherClientsFreeWhenOneClientFails() {
		fail(JULIEN, CLIENT, 5);

		assertThat(throttle.waitBefore(JULIEN, "10.0.0.2")).isEmpty();
		assertThat(throttle.waitBefore("karim", CLIENT)).isEmpty();
	}

	@Test
	void slowsAnAddressDownAfterTwentyFailuresFromAnyClient() {
		for (int client = 1; client <= 20; client++) {
			fail(JULIEN, "10.0.1." + client, 1);
			clock.advance(Duration.ofMinutes(1));
		}

		assertThat(throttle.waitBefore(JULIEN, "10.0.2.1")).contains(Duration.ofMinutes(40));
		assertThat(throttle.waitBefore("karim", "10.0.2.1")).isEmpty();

		clock.advance(Duration.ofMinutes(40));
		assertThat(throttle.waitBefore(JULIEN, "10.0.2.1")).isEmpty();
	}

	@Test
	void reservesEachAttemptAsAFailureBeforeThePasswordIsChecked() {
		for (int attempt = 1; attempt <= 5; attempt++) {
			assertThat(throttle.begin(JULIEN, CLIENT)).isEmpty();
		}

		assertThat(throttle.begin(JULIEN, CLIENT)).contains(Duration.ofSeconds(30));
	}

	@Test
	void givesBackTheReservedAttemptOnSuccess() {
		for (int client = 1; client <= 19; client++) {
			fail(JULIEN, "10.0.1." + client, 1);
		}
		assertThat(throttle.begin(JULIEN, CLIENT)).isEmpty();
		throttle.recordSuccess(JULIEN, CLIENT);

		assertThat(throttle.waitBefore(JULIEN, "10.0.2.1")).isEmpty();
	}

	@Test
	void slowsAClientDownAfterAHundredFailuresOnAnyAddresses() {
		for (int address = 1; address <= 100; address++) {
			fail("address" + address, CLIENT, 1);
			clock.advance(Duration.ofSeconds(6));
		}

		assertThat(throttle.waitBefore("karim", CLIENT)).contains(Duration.ofMinutes(5));
		assertThat(throttle.waitBefore("karim", "10.0.0.2")).isEmpty();

		clock.advance(Duration.ofMinutes(5));
		assertThat(throttle.waitBefore("karim", CLIENT)).isEmpty();
	}

	@Test
	void groupsIpv6ClientsByTheirSlash64Network() {
		assertThat(LoginThrottle.clientKey("2001:db8:1:2:3:4:5:6"))
			.isEqualTo(LoginThrottle.clientKey("2001:db8:1:2:ffff::1"))
			.isEqualTo("2001:db8:1:2::/64");
		assertThat(LoginThrottle.clientKey("2001:db8:1:3::1")).isEqualTo("2001:db8:1:3::/64");
	}

	@Test
	void keepsIpv4ClientsAndUnreadableAddressesAsTheyAre() {
		assertThat(LoginThrottle.clientKey("192.0.2.10")).isEqualTo("192.0.2.10");
		assertThat(LoginThrottle.clientKey("::ffff:192.0.2.10")).isEqualTo("192.0.2.10");
		assertThat(LoginThrottle.clientKey("unknown")).isEqualTo("unknown");
	}

	@Test
	void forgetsCouplesAfterADayWithoutFailure() {
		fail(JULIEN, CLIENT, 4);

		clock.advance(Duration.ofHours(24));
		assertThat(throttle.waitBefore(JULIEN, CLIENT)).isEmpty();
		assertThat(throttle.trackedKeys()).isZero();

		fail(JULIEN, CLIENT, 1);
		assertThat(throttle.waitBefore(JULIEN, CLIENT)).isEmpty();
	}

	@Test
	void neverTracksMoreThanTheMaximumNumberOfKeys() {
		for (int address = 0; address < LoginThrottle.MAX_TRACKED_KEYS + 5; address++) {
			fail("address" + address, client(address), 1);
		}
		assertThat(throttle.trackedKeys()).isEqualTo(LoginThrottle.MAX_TRACKED_KEYS);

		int latest = LoginThrottle.MAX_TRACKED_KEYS + 4;
		fail("address" + latest, client(latest), 4);
		assertThat(throttle.waitBefore("address" + latest, client(latest))).contains(Duration.ofSeconds(30));
	}

	@Test
	void evictsFreeKeysBeforeSlowedDownOnes() {
		fail(JULIEN, CLIENT, 5);
		clock.advance(Duration.ofSeconds(1));

		for (int address = 0; address < LoginThrottle.MAX_TRACKED_KEYS; address++) {
			fail("address" + address, client(address), 1);
		}

		assertThat(throttle.trackedKeys()).isEqualTo(LoginThrottle.MAX_TRACKED_KEYS);
		assertThat(throttle.waitBefore(JULIEN, CLIENT)).contains(Duration.ofSeconds(29));
	}

	private void fail(String address, String client, int times) {
		for (int i = 0; i < times; i++) {
			assertThat(throttle.begin(address, client)).isEmpty();
		}
	}

	private static String client(int number) {
		return "10.2." + (number / 250) + "." + (number % 250);
	}

	private void failAfterWaiting(int times) {
		for (int i = 0; i < times; i++) {
			clock.advance(throttle.waitBefore(JULIEN, CLIENT).orElseThrow());
			fail(JULIEN, CLIENT, 1);
		}
	}

}
