package fr.nomadesduballon.avisstades.stadiums;

import java.util.List;
import java.util.UUID;

/**
 * Stadium as shown on its page.
 *
 * @param id identifier of the stadium
 * @param slug readable identifier used in the address of the page
 * @param name name in common use
 * @param city city where the stadium stands, in French
 * @param country country, in French
 * @param clubs clubs playing there, by name; empty when there is none
 * @param capacity number of seats, or null when unknown
 * @param photo photo chosen by the administrators, or null
 */
record StadiumDetails(UUID id, String slug, String name, String city, String country, List<String> clubs,
		Integer capacity, StadiumPhoto photo) {

	StadiumDetails with(StadiumPhoto newPhoto) {
		return new StadiumDetails(id, slug, name, city, country, clubs, capacity, newPhoto);
	}
}
