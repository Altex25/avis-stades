package fr.nomadesduballon.avisstades.users;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * Persistence of accounts; pseudos and e-mail addresses are unique regardless of case.
 */
interface AccountRepository extends JpaRepository<Account, UUID> {

	boolean existsByPseudoIgnoreCase(String pseudo);

	/**
	 * Finds the account of an address already normalized by {@link Account#normalizeEmail(String)}, through the
	 * index on the lower-case address.
	 */
	@Query("select a from Account a where lower(a.email) = :email")
	Optional<Account> findByNormalizedEmail(String email);

	@Modifying
	@Query("delete from Account a where a.status = fr.nomadesduballon.avisstades.users.AccountStatus.UNVERIFIED and a.createdAt < :before")
	int deleteUnverifiedCreatedBefore(Instant before);

}
