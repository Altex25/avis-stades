package fr.nomadesduballon.avisstades.stadiums;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What the other modules may ask about the catalogue.
 */
public interface StadiumDirectory {

	/**
	 * Whether the catalogue has this stadium. A stadium is never removed from it.
	 */
	boolean exists(UUID stadiumId);

	/**
	 * Name of a stadium, or nothing if the catalogue does not have it.
	 */
	Optional<String> nameOf(UUID stadiumId);

	/**
	 * Names and addresses of several stadiums; those that the catalogue does not have are absent.
	 */
	Map<UUID, StadiumLabel> labels(Collection<UUID> stadiumIds);

	/**
	 * What is needed to show a stadium and lead to its page.
	 *
	 * @param slug last part of the address of its page
	 */
	record StadiumLabel(String slug, String name) {
	}

}
