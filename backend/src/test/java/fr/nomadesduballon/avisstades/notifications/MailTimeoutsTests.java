package fr.nomadesduballon.avisstades.notifications;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.Properties;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

/**
 * Limits on the mail server: without them, a server that stops answering would hold the application for ever.
 */
class MailTimeoutsTests {

	@ParameterizedTest
	@ValueSource(strings = { "connectiontimeout", "timeout", "writetimeout" })
	void givesUpOnASilentServer(String limit) throws IOException {
		Properties settings = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));

		assertThat(settings.getProperty("spring.mail.properties.mail.smtp." + limit)).asInt().isBetween(1, 10_000);
	}

}
