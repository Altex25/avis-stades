package fr.nomadesduballon.avisstades.users;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes the role of an account. Administrators are locked first, then the account, so that two simultaneous
 * changes cannot both remove an administrator and leave none. A change expires the one-time codes not used yet, is
 * logged in the same transaction and announced to the holder of the account by an event; asking for the current role
 * changes nothing.
 */
@Service
class AccountRoles {

	private final AccountRepository accounts;

	private final RoleChangeRepository roleChanges;

	private final OneTimeCodeRepository oneTimeCodes;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	AccountRoles(AccountRepository accounts, RoleChangeRepository roleChanges, OneTimeCodeRepository oneTimeCodes,
			ApplicationEventPublisher events, Clock clock) {
		this.accounts = accounts;
		this.roleChanges = roleChanges;
		this.oneTimeCodes = oneTimeCodes;
		this.events = events;
		this.clock = clock;
	}

	@Transactional
	ChangedRole change(UUID accountId, AccountRole role, UUID authorId) {
		List<Account> admins = accounts.lockAdmins();
		Account account = accounts.findLockedById(accountId).orElseThrow(AccountNotFoundException::new);
		if (!account.isVerified()) {
			throw new AccountNotVerifiedException();
		}
		AccountRole previous = account.getRole();
		if (previous != role) {
			if (previous == AccountRole.ADMIN && admins.size() <= 1) {
				throw new LastAdminException(accountId);
			}
			Instant now = clock.instant();
			account.changeRole(role, now);
			oneTimeCodes.expireUnusedOf(accountId, now);
			roleChanges.save(RoleChange.of(accountId, authorId, previous, role, now));
			events.publishEvent(new AccountRoleChanged(accountId, account.getPseudo(), account.getEmail(),
					previous.name(), role.name(), now));
		}
		return new ChangedRole(AdminAccountView.of(account), previous);
	}

	/**
	 * Outcome of a change of role.
	 *
	 * @param account the account after the change
	 * @param previousRole its role before the change, equal to its current role when nothing changed
	 */
	record ChangedRole(AdminAccountView account, AccountRole previousRole) {

		boolean changed() {
			return previousRole != account.role();
		}

	}

}
