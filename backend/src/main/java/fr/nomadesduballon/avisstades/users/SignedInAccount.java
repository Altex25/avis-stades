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
 * session hold the e-mail address, and its password hash is erased once the password is checked.
 */
final class SignedInAccount implements UserDetails, CredentialsContainer {

	private static final List<GrantedAuthority> AUTHORITIES = List.of(new SimpleGrantedAuthority("ROLE_USER"));

	private final UUID id;

	private final String pseudo;

	private final boolean verified;

	private String passwordHash;

	SignedInAccount(UUID id, String pseudo, String passwordHash, boolean verified) {
		this.id = id;
		this.pseudo = pseudo;
		this.passwordHash = passwordHash;
		this.verified = verified;
	}

	UUID id() {
		return id;
	}

	String pseudo() {
		return pseudo;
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
		return AUTHORITIES;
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
