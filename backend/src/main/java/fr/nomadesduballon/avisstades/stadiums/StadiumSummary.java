package fr.nomadesduballon.avisstades.stadiums;

import java.util.List;
import java.util.UUID;

/**
 * Stadium as shown in a list.
 *
 * @param id identifier of the stadium
 * @param slug readable identifier used in the address of its page
 * @param name name in common use
 * @param city city where the stadium stands, in French
 * @param country country, in French
 * @param clubs clubs playing there, by name; empty when there is none
 */
record StadiumSummary(UUID id, String slug, String name, String city, String country, List<String> clubs) {
}
