package fr.nomadesduballon.avisstades;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PlainTextTests {

	@Test
	void cleansTexts() {
		assertThat(PlainText.clean("  Belle\r\nambiance\t! \n")).isEqualTo("Belle\nambiance\t!");
		assertThat(PlainText.clean(" \n\t ")).isNull();
		assertThat(PlainText.clean(null)).isNull();
	}

	@ParameterizedTest
	@ValueSource(strings = { "a\u0000b", "a\uD83D", "\uDE00b", "a\u0007b" })
	void refusesCharactersThatCannotBeStored(String text) {
		assertThat(PlainText.isStorable(text)).isFalse();
	}

	@Test
	void keepsEmojisTabulationsAndLineFeeds() {
		assertThat(PlainText.isStorable("Top 🏟️\tet\nbien")).isTrue();
	}

}
