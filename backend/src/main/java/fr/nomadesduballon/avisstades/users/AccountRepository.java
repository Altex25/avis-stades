package fr.nomadesduballon.avisstades.users;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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

	@Query("select a from Account a where lower(a.email) = :email and a.status = fr.nomadesduballon.avisstades.users.AccountStatus.VERIFIED")
	Optional<Account> findVerifiedByNormalizedEmail(String email);

	/**
	 * Verified accounts whose lower-case pseudo starts with this prefix, given lower-case with {@code \}, {@code %}
	 * and {@code _} escaped by a backslash, ordered by pseudo.
	 */
	@Query("select a from Account a where a.status = fr.nomadesduballon.avisstades.users.AccountStatus.VERIFIED and lower(a.pseudo) like concat(:prefix, '%') escape '\\' order by lower(a.pseudo)")
	List<Account> findVerifiedByPseudoPrefix(String prefix, Pageable page);

	@Query("select a from Account a where a.role <> fr.nomadesduballon.avisstades.users.AccountRole.MEMBER")
	List<Account> findTeam();

	/**
	 * Locks every administrator, always in the same order, until the end of the transaction.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from Account a where a.role = fr.nomadesduballon.avisstades.users.AccountRole.ADMIN order by a.id")
	List<Account> lockAdmins();

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Account> findLockedById(UUID id);

	@Modifying
	@Query("delete from Account a where a.status = fr.nomadesduballon.avisstades.users.AccountStatus.UNVERIFIED and a.createdAt < :before")
	int deleteUnverifiedCreatedBefore(Instant before);

}
