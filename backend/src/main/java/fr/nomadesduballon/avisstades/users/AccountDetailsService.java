package fr.nomadesduballon.avisstades.users;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

/**
 * Finds the account of an e-mail address, whatever its case, for the password check.
 */
class AccountDetailsService implements UserDetailsService {

	private final AccountRepository accounts;

	AccountDetailsService(AccountRepository accounts) {
		this.accounts = accounts;
	}

	@Override
	public UserDetails loadUserByUsername(String email) {
		return accounts.findByNormalizedEmail(Account.normalizeEmail(email))
			.map(account -> new SignedInAccount(account.getId(), account.getPseudo(), account.getPasswordHash(),
					account.isVerified(), account.getRole()))
			.orElseThrow(() -> new UsernameNotFoundException("Unknown account"));
	}

}
