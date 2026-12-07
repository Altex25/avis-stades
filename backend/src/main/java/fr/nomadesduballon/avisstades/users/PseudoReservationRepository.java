package fr.nomadesduballon.avisstades.users;

import java.time.Instant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * Persistence of pseudo reservations, keyed by the lower-case pseudo.
 */
interface PseudoReservationRepository extends JpaRepository<PseudoReservation, String> {

	boolean existsByPseudoKeyAndExpiresAtAfter(String pseudoKey, Instant now);

	@Modifying
	@Query("delete from PseudoReservation r where r.expiresAt <= :now")
	int deleteExpired(Instant now);

}
