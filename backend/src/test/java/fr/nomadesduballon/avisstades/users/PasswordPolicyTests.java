package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordPolicyTests {

	@ParameterizedTest
	@ValueSource(strings = { "Tribune-Nord7", "Supporters2026Lens" })
	void acceptsThePasswordsRecommendedByTheCnil(String password) {
		assertThat(PasswordPolicy.isStrong(password)).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "Court-1a", "Tribune-Nord", "tribune-nord7", "TRIBUNE-NORD7", "Supporters202",
			"supportersdulosc202", "allez les sang et or ce soir", "aaaaaaaaaaaaaaaaaaaaaaaa", "ABCDEFGHIJK1-ª" })
	void refusesShortOrPoorPasswordsIncludingPassphrases(String password) {
		assertThat(PasswordPolicy.isStrong(password)).isFalse();
	}

	@Test
	void countsTheLengthLimitInUtf8BytesLikeBcrypt() {
		String seventyTwoBytes = "é".repeat(36);

		assertThat(PasswordPolicy.isTooLong(seventyTwoBytes)).isFalse();
		assertThat(PasswordPolicy.isTooLong(seventyTwoBytes + "a")).isTrue();
		assertThat(PasswordPolicy.isStrong("Tribune-Nord7" + "é".repeat(29) + "a")).isTrue();
		assertThat(PasswordPolicy.isStrong("Tribune-Nord7" + "é".repeat(30))).isFalse();
	}

}
