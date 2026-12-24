package fr.nomadesduballon.avisstades.users;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * Persistence of one-time codes. An attempt is counted by one conditional update before the code is compared: the
 * row stays locked until the end of the check, so requests sent at the same moment are compared one at a time and can
 * neither use a code twice nor exceed the allowed attempts.
 */
interface OneTimeCodeRepository extends JpaRepository<OneTimeCode, UUID> {

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update OneTimeCode c set c.attempts = c.attempts + 1
			where c.id = :id and c.accountId = :accountId
			and c.usedAt is null and c.expiresAt > :now and c.attempts < :maxAttempts""")
	int recordAttempt(UUID id, UUID accountId, Instant now, int maxAttempts);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update OneTimeCode c set c.usedAt = :now
			where c.id = :id and c.accountId = :accountId and c.codeHmac = :codeHmac
			and c.usedAt is null and c.expiresAt > :now""")
	int consume(UUID id, UUID accountId, String codeHmac, Instant now);

	@Query("""
			select c.createdAt from OneTimeCode c
			where c.accountId = :accountId and c.createdAt > :after and c.usedAt is null and c.attempts >= :maxAttempts
			order by c.createdAt""")
	List<Instant> exhaustedSince(UUID accountId, Instant after, int maxAttempts);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update OneTimeCode c set c.expiresAt = :now where c.accountId = :accountId and c.usedAt is null and c.expiresAt > :now")
	void expireUnusedOf(UUID accountId, Instant now);

	Optional<OneTimeCode> findFirstByAccountIdOrderByCreatedAtDesc(UUID accountId);

	Optional<OneTimeCode> findFirstByAccountIdAndCreatedAtAfterOrderByCreatedAtAsc(UUID accountId, Instant after);

	long countByAccountIdAndCreatedAtAfter(UUID accountId, Instant after);

	@Modifying
	@Query("delete from OneTimeCode c where c.expiresAt <= :limit")
	int deleteExpiredBefore(Instant limit);

}
