package fr.nomadesduballon.avisstades.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import fr.nomadesduballon.avisstades.MutableClock;
import fr.nomadesduballon.avisstades.TestcontainersConfiguration;
import fr.nomadesduballon.avisstades.users.SignedInTestSupport.SignedIn;

@Import({ TestcontainersConfiguration.class, AccountRegistrationTests.Clocks.class })
@SpringBootTest
@AutoConfigureMockMvc
class AccountStateFilterTests {

	private static final AtomicInteger SEQUENCE = new AtomicInteger();

	@Autowired
	MockMvcTester mvc;

	@MockitoSpyBean
	AccountRepository accounts;

	@Autowired
	PasswordEncoder passwordEncoder;

	@Autowired
	MutableClock clock;

	@MockitoBean
	JavaMailSender mailSender;

	private final int test = SEQUENCE.incrementAndGet();

	private final String email = "filter" + test + "@example.org";

	@AfterEach
	void deleteAccounts() {
		accounts.deleteAll();
		clock.advance(Duration.ofHours(2));
	}

	@Test
	void leavesThePwaFilesAlone() {
		SignedIn member = support().signedIn("Filter" + test, email, AccountRole.MEMBER);
		clearInvocations(accounts);

		mvc.get().uri("/").session(member.session()).exchange();

		verify(accounts, never()).findById(any());
	}

	@Test
	void readsTheAccountOnEveryApiRequest() {
		SignedIn member = support().signedIn("Filter" + test, email, AccountRole.MEMBER);
		clearInvocations(accounts);

		support().currentSession(member.session());

		verify(accounts).findById(any(UUID.class));
	}

	@Test
	void failsWhenTheDatabaseCannotBeRead() {
		SignedIn member = support().signedIn("Filter" + test, email, AccountRole.MEMBER);
		doThrow(new DataAccessResourceFailureException("Database down")).when(accounts).findById(any());

		MvcTestResult result = support().currentSession(member.session());

		assertThat(result).hasFailed();
		assertThat(result.getUnresolvedException()).isInstanceOf(DataAccessResourceFailureException.class);
	}

	private SignedInTestSupport support() {
		return new SignedInTestSupport(mvc, accounts, passwordEncoder, clock, "10.6.0." + test);
	}

}
