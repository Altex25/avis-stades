package fr.nomadesduballon.avisstades.notifications;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import fr.nomadesduballon.avisstades.MutableClock;

class MailerTests {

	private final JavaMailSender mailSender = mock();

	private final Mailer mailer = new Mailer(mailSender, "no-reply@example.org", 2,
			new MutableClock(Instant.parse("2026-12-26T09:00:00Z")));

	@Test
	void neverWritesToAnInvalidAddress() {
		for (int attempt = 0; attempt < 3; attempt++) {
			mailer.send("demo-1@demo.invalid", "Objet", "Texte");
			mailer.sendRegardlessOfCeiling("demo-1@demo.INVALID", "Objet", "Texte");
			mailer.sendIfHalfOfTheCeilingIsFree("demo-1@demo.invalid", "Objet", "Texte");
		}
		verify(mailSender, never()).send(any(SimpleMailMessage.class));

		mailer.send("marc@example.org", "Objet", "Texte");
		mailer.send("julien@example.org", "Objet", "Texte");

		verify(mailSender, times(2)).send(any(SimpleMailMessage.class));
	}

}
