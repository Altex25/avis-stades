package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordPolicyTests {

	@ParameterizedTest
	@ValueSource(strings = { "Tribune-Nord7", "Supporters2026Lens", "allez les sang et or ce soir" })
	void acceptsThePasswordsRecommendedByTheCnil(String password) {
		assertThat(PasswordPolicy.isStrong(password)).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "Court-1a", "Tribune-Nord", "tribune-nord7", "TRIBUNE-NORD7", "Supporters202",
			"supportersdulosc202", "allez les sang et o", "aaaaaaaaaaaaaaaaaaaaaaaa", "abababababababababababab" })
	void refusesShortPoorOrRepetitivePasswords(String password) {
		assertThat(PasswordPolicy.isStrong(password)).isFalse();
	}

	@Test
	void countsTheLengthLimitInUtf8BytesLikeBcrypt() {
		String seventyTwoBytes = "é".repeat(36);

		assertThat(PasswordPolicy.isTooLong(seventyTwoBytes)).isFalse();
		assertThat(PasswordPolicy.isTooLong(seventyTwoBytes + "a")).isTrue();
		assertThat(PasswordPolicy
			.isStrong("Une très longue phrase de passe accentuée, écrite à l'été près du stade Félix-Bollaert"))
			.isFalse();
	}

}
