package fr.nomadesduballon.avisstades.users;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * Persistence of e-mail verification tokens.
 */
interface EmailVerificationTokenRepository extends JpaRepository<EmailVerificationToken, String> {

	@Modifying
	@Query("delete from EmailVerificationToken t where t.accountId = :accountId and t.usedAt is null")
	void deleteUnusedOf(UUID accountId);

	@Modifying
	@Query("delete from EmailVerificationToken t where t.usedAt is not null or t.expiresAt <= :now")
	int deleteUsedOrExpired(Instant now);

}
