package fr.nomadesduballon.avisstades.stadiums;

import java.util.UUID;

/**
 * What the other modules may ask about the catalogue.
 */
public interface StadiumDirectory {

	/**
	 * Whether the catalogue has this stadium. A stadium is never removed from it.
	 */
	boolean exists(UUID stadiumId);

}
