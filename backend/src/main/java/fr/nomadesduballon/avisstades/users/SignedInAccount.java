package fr.nomadesduballon.avisstades.users;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * Account as seen by Spring Security. Its user name is the account identifier, so that neither logs nor the
 * session hold the e-mail address, and its password hash is erased once the password is checked. Its role, read at
 * sign-in and on every API request, gives its authorities: an administrator is also a moderator.
 */
final class SignedInAccount implements UserDetails, CredentialsContainer {

	private final UUID id;

	private final String pseudo;

	private final boolean verified;

	private final AccountRole role;

	private String passwordHash;

	SignedInAccount(UUID id, String pseudo, String passwordHash, boolean verified, AccountRole role) {
		this.id = id;
		this.pseudo = pseudo;
		this.passwordHash = passwordHash;
		this.verified = verified;
		this.role = role;
	}

	/**
	 * The account as it is stored now, without its password hash, to bring a session up to date.
	 */
	static SignedInAccount from(Account account) {
		return new SignedInAccount(account.getId(), account.getPseudo(), null, account.isVerified(), account.getRole());
	}

	UUID id() {
		return id;
	}

	String pseudo() {
		return pseudo;
	}

	AccountRole role() {
		return role;
	}

	@Override
	public String getUsername() {
		return id.toString();
	}

	@Override
	public String getPassword() {
		return passwordHash;
	}

	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return switch (role) {
			case MEMBER -> List.of(new SimpleGrantedAuthority("ROLE_MEMBER"));
			case MODERATOR -> List.of(new SimpleGrantedAuthority("ROLE_MODERATOR"));
			case ADMIN -> List.of(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("ROLE_MODERATOR"));
		};
	}

	@Override
	public boolean isEnabled() {
		return verified;
	}

	@Override
	public void eraseCredentials() {
		passwordHash = null;
	}

}
