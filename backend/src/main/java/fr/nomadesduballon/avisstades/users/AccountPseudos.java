package fr.nomadesduballon.avisstades.users;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Public names of accounts, for the modules that show who wrote something. Nothing else about an account is given.
 */
public interface AccountPseudos {

	/**
	 * Pseudo of each of these accounts; an account that does not exist, or no longer, is absent.
	 */
	Map<UUID, String> of(Collection<UUID> accountIds);

}
