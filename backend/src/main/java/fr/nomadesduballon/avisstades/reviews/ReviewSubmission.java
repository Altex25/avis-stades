package fr.nomadesduballon.avisstades.reviews;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Review as it is received, before any check: everything may be missing.
 *
 * @param id identifier created by the author's device, the same each time the review is sent again
 * @param visitedOn day of the visit
 * @param ratings value given to each criterion
 * @param costs amount in euros of each expense item
 * @param transport main means of transport
 * @param departureCity where the trip started; never made public
 * @param comment plain text
 * @param photos what the photos show, in the order of the files; may be missing
 */
record ReviewSubmission(UUID id, LocalDate visitedOn, Map<Criterion, BigDecimal> ratings,
		Map<CostType, BigDecimal> costs, TransportMode transport, String departureCity, String comment,
		List<PhotoSubmission> photos) {
}
