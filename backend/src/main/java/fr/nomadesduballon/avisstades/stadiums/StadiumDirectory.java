package fr.nomadesduballon.avisstades.stadiums;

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

}
