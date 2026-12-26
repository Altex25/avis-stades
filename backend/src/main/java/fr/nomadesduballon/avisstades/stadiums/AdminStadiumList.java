package fr.nomadesduballon.avisstades.stadiums;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Stadiums as administrators see them in a list.
 *
 * @param total number of stadiums in the catalogue, whatever the search
 * @param withPhoto number of stadiums with a photo, whatever the search
 * @param stadiums stadiums found, by name
 */
record AdminStadiumList(int total, int withPhoto, List<Item> stadiums) {

	/**
	 * Stadium of the list.
	 *
	 * @param id identifier of the stadium
	 * @param slug readable identifier used in addresses
	 * @param name name in common use
	 * @param city city where the stadium stands, in French
	 * @param country country, in French
	 * @param clubs clubs playing there, by name
	 * @param hasPhoto whether its page shows a photo
	 */
	record Item(UUID id, String slug, String name, String city, String country, List<String> clubs,
			boolean hasPhoto) {

		static Item of(StadiumSummary stadium, Set<UUID> withPhoto) {
			return new Item(stadium.id(), stadium.slug(), stadium.name(), stadium.city(), stadium.country(),
					stadium.clubs(), withPhoto.contains(stadium.id()));
		}

	}

}
