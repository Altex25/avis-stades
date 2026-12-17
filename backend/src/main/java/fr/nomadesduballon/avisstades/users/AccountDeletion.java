package fr.nomadesduballon.avisstades.users;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes an account at the request of its holder. Administrators are locked first, then the account, so that two
 * administrators leaving at once cannot leave none. The pseudo is held for a while so that nobody takes it at once;
 * the database deletes the confirmation links and one-time codes of the account and keeps the role log without it.
 * The deletion is announced to the other modules, and the e-mail to the former holder is requested apart.
 */
@Service
class AccountDeletion {

	static final Duration PSEUDO_HOLD = Duration.ofDays(7);

	private final AccountRepository accounts;

	private final PseudoReservationRepository reservations;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	AccountDeletion(AccountRepository accounts, PseudoReservationRepository reservations,
			ApplicationEventPublisher events, Clock clock) {
		this.accounts = accounts;
		this.reservations = reservations;
		this.events = events;
		this.clock = clock;
	}

	@Transactional
	void delete(UUID accountId) {
		List<Account> admins = accounts.lockAdmins();
		Account account = accounts.findLockedById(accountId).orElseThrow(AccountNotFoundException::new);
		if (account.getRole() == AccountRole.ADMIN && admins.size() <= 1) {
			throw new LastAdminException(accountId);
		}
		Instant now = clock.instant();
		reservations.save(new PseudoReservation(PseudoReservation.key(account.getPseudo()), now.plus(PSEUDO_HOLD)));
		accounts.delete(account);
		accounts.flush();
		events.publishEvent(new AccountDeleted(accountId, now));
		events.publishEvent(new AccountDeletionEmailRequested(account.getPseudo(), account.getEmail(), now));
	}

}
