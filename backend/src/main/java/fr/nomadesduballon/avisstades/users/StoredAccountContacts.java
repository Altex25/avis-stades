package fr.nomadesduballon.avisstades.users;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

/**
 * Reads addresses from the stored accounts.
 */
@Component
class StoredAccountContacts implements AccountContacts {

	private final AccountRepository accounts;

	StoredAccountContacts(AccountRepository accounts) {
		this.accounts = accounts;
	}

	@Override
	public Optional<Contact> of(UUID accountId) {
		return accounts.findById(accountId).map(StoredAccountContacts::contact);
	}

	@Override
	public List<Contact> team() {
		return accounts.findTeam().stream().map(StoredAccountContacts::contact).toList();
	}

	private static Contact contact(Account account) {
		return new Contact(account.getPseudo(), account.getEmail());
	}

}
