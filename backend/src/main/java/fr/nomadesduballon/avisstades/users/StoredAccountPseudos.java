package fr.nomadesduballon.avisstades.users;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

/**
 * Reads pseudos from the stored accounts.
 */
@Component
class StoredAccountPseudos implements AccountPseudos {

	private final AccountRepository accounts;

	StoredAccountPseudos(AccountRepository accounts) {
		this.accounts = accounts;
	}

	@Override
	public Map<UUID, String> of(Collection<UUID> accountIds) {
		return accounts.findAllById(accountIds)
			.stream()
			.collect(Collectors.toUnmodifiableMap(Account::getId, Account::getPseudo));
	}

}
