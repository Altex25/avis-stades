package fr.nomadesduballon.avisstades.notifications;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Sends plain text e-mails within a daily ceiling kept below the quota of the e-mail provider. Every e-mail counts;
 * whether one is still sent near or above the ceiling depends on what would be lost. A delivery failure is logged and
 * rethrown without the message of the mail server, which often quotes the address.
 */
@Component
class Mailer {

	private static final Logger LOG = LoggerFactory.getLogger(Mailer.class);

	private final JavaMailSender mailSender;

	private final String from;

	private final int dailyCeiling;

	private final Clock clock;

	private LocalDate day;

	private int sentToday;

	Mailer(JavaMailSender mailSender, @Value("${app.mail.from}") String from,
			@Value("${app.mail.daily-ceiling:250}") int dailyCeiling, Clock clock) {
		this.mailSender = mailSender;
		this.from = from;
		this.dailyCeiling = dailyCeiling;
		this.clock = clock;
	}

	/**
	 * Sends an e-mail unless the ceiling of the day is reached.
	 */
	void send(String to, String subject, String text) {
		sendBelow(dailyCeiling, to, subject, text);
	}

	/**
	 * Sends an e-mail that can be missed, only while half of the ceiling is still free for the others.
	 */
	void sendIfHalfOfTheCeilingIsFree(String to, String subject, String text) {
		sendBelow(dailyCeiling / 2, to, subject, text);
	}

	/**
	 * Sends an e-mail that must not be missed, whatever was sent before.
	 */
	void sendRegardlessOfCeiling(String to, String subject, String text) {
		if (isFictitious(to)) {
			return;
		}
		countBelow(Integer.MAX_VALUE);
		mail(to, subject, text);
	}

	private void sendBelow(int limit, String to, String subject, String text) {
		if (isFictitious(to)) {
			return;
		}
		if (!countBelow(limit)) {
			LOG.warn("E-mail not sent: {} e-mails already sent today, out of a daily ceiling of {}", limit, dailyCeiling);
			return;
		}
		mail(to, subject, text);
	}

	/**
	 * Whether an address can never receive anything: the accounts of the demo reviews use the reserved domain
	 * {@code .invalid}, and bounces would harm the reputation of the sender.
	 */
	private static boolean isFictitious(String address) {
		return address.toLowerCase(Locale.ROOT).endsWith(".invalid");
	}

	private void mail(String to, String subject, String text) {
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(from);
		message.setTo(to);
		message.setSubject(subject);
		message.setText(text);
		try {
			mailSender.send(message);
		}
		catch (MailException exception) {
			EmailNotSentException failure = new EmailNotSentException(exception);
			LOG.warn(failure.getMessage());
			throw failure;
		}
	}

	private synchronized boolean countBelow(int limit) {
		LocalDate today = LocalDate.ofInstant(Instant.now(clock), ZoneOffset.UTC);
		if (!today.equals(day)) {
			day = today;
			sentToday = 0;
		}
		if (sentToday >= limit) {
			return false;
		}
		sentToday++;
		return true;
	}

}
