package fr.nomadesduballon.avisstades.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.moderation.DecisionNotices;
import fr.nomadesduballon.avisstades.moderation.DecisionNotices.Notice;
import fr.nomadesduballon.avisstades.moderation.DecisionOutcome;
import fr.nomadesduballon.avisstades.moderation.ReportReason;
import fr.nomadesduballon.avisstades.moderation.ReportedReviewRemoved;
import fr.nomadesduballon.avisstades.moderation.ReviewModerated;
import fr.nomadesduballon.avisstades.moderation.ReviewRemoved;
import fr.nomadesduballon.avisstades.moderation.ReviewReported;
import fr.nomadesduballon.avisstades.users.AccountContacts;
import fr.nomadesduballon.avisstades.users.AccountContacts.Contact;
import fr.nomadesduballon.avisstades.users.VerificationEmailRequested;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class EmailConnectionTests {

	private static final UUID MEMBER = UUID.randomUUID();

	private static final UUID DECISION = UUID.randomUUID();

	private static final UUID STADIUM = UUID.randomUUID();

	@Autowired
	ApplicationEventPublisher events;

	@Autowired
	TransactionTemplate transaction;

	@Autowired
	HikariDataSource connections;

	@Autowired
	JdbcClient jdbc;

	@MockitoBean
	JavaMailSender mailSender;

	@MockitoBean
	AccountContacts contacts;

	@MockitoBean
	DecisionNotices notices;

	@Test
	void sendsEveryEmailWithoutHoldingAConnection() {
		Queue<Boolean> free = new ConcurrentLinkedQueue<>();
		doAnswer(sending -> free.add(everyConnectionIsReleased())).when(mailSender).send(any(SimpleMailMessage.class));
		when(contacts.of(MEMBER)).thenReturn(Optional.of(new Contact("Julien", "julien@example.org")));
		when(notices.of(DECISION)).thenReturn(Optional.of(new Notice(MEMBER, STADIUM, LocalDate.of(2026, 11, 9),
				DecisionOutcome.HIDDEN, ReportReason.FAKE, "Visite impossible.", Instant.now(), List.of(MEMBER))));

		publish(new VerificationEmailRequested("Julien", "julien@example.org", "https://example.org"), 1, free);
		publish(new ReviewReported(MEMBER, STADIUM, ReportReason.FAKE, Instant.now()), 2, free);
		publish(new ReviewModerated(DECISION), 4, free);

		publish(new ReviewRemoved(DECISION, MEMBER, STADIUM, LocalDate.of(2026, 11, 9), ReportReason.FAKE, "Faux.",
				Instant.now(), true), 5, free);
		publish(new ReportedReviewRemoved(DECISION, STADIUM, List.of(MEMBER)), 6, free);

		assertThat(free).hasSize(6).containsOnly(true);
	}

	private void publish(Object event, int emailsSoFar, Queue<Boolean> sent) {
		transaction.executeWithoutResult(status -> events.publishEvent(event));
		await().atMost(Duration.ofSeconds(10))
			.until(() -> sent.size() == emailsSoFar && jdbc.sql("SELECT count(*) FROM event_publication")
				.query(Integer.class)
				.single() == 0);
	}

	private boolean everyConnectionIsReleased() throws InterruptedException {
		for (int attempt = 0; attempt < 20; attempt++) {
			if (connections.getHikariPoolMXBean().getActiveConnections() == 0) {
				return true;
			}
			Thread.sleep(50);
		}
		return false;
	}

}
