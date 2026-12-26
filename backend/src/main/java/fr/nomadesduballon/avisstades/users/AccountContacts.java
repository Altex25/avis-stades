package fr.nomadesduballon.avisstades.users;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * How to write to the holder of an account, for the module that sends e-mails. The address is read when an e-mail is
 * sent, so that no event has to carry it.
 */
public interface AccountContacts {

	/**
	 * Finds the holder of an account; an account that does not exist, or no longer, is absent.
	 */
	Optional<Contact> of(UUID accountId);

	/**
	 * Moderators and administrators.
	 */
	List<Contact> team();

	/**
	 * Holder of an account. Its description leaves the address out.
	 *
	 * @param pseudo public name of the account
	 * @param email address of the account
	 */
	record Contact(String pseudo, String email) {

		@Override
		public String toString() {
			return "Contact[pseudo=" + pseudo + "]";
		}

	}

}
