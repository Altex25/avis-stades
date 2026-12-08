package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.io.IOException;
import java.util.Properties;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

class OneTimeCodesTests {

	private static final String KEY = "test-key-of-at-least-thirty-two-characters";

	private final OneTimeCodes codes = new OneTimeCodes(KEY);

	@Test
	void keepsNoKeyInTheConfigurationSharedByAllProfiles() throws IOException {
		Properties base = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));

		assertThat(base.getProperty("app.security.one-time-code-key")).isEqualTo("${ONE_TIME_CODE_KEY}");
	}

	@Test
	void generatesSixDigitsIncludingLeadingZeros() {
		assertThat(IntStream.range(0, 1_000).mapToObj(draw -> codes.generate())).allMatch(code -> code.matches("\\d{6}"));
	}

	@Test
	void hashesWithTheServerKey() {
		String hmac = codes.hmac("482913");

		assertThat(hmac).hasSize(64).isEqualTo(codes.hmac("482913"));
		assertThat(new OneTimeCodes(KEY + "-other").hmac("482913")).isNotEqualTo(hmac);
		assertThat(hmac).isNotEqualTo(VerificationTokens.hash("482913"));
	}

	@Test
	void refusesAKeyShorterThan32Characters() {
		assertThatIllegalArgumentException().isThrownBy(() -> new OneTimeCodes("too-short"));
	}

}
