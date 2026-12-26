package fr.nomadesduballon.avisstades.photos;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Tells which photos are still used. Each module that keeps photos provides one: without it, its photos would be erased.
 */
public interface PhotoUsage {

	/**
	 * Those of these photos that this module uses. It must fail rather than answer without knowing.
	 */
	Set<UUID> used(Collection<UUID> keys);

}
