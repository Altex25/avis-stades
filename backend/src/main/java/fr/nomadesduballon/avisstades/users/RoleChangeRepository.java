package fr.nomadesduballon.avisstades.users;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/**
 * Persistence of the role-change log.
 */
interface RoleChangeRepository extends JpaRepository<RoleChange, UUID> {

	/**
	 * The latest changes first, with the pseudos of the accounts that still exist.
	 */
	@Query("""
			select new fr.nomadesduballon.avisstades.users.RoleChangeView(change.changedAt, author.pseudo, account.pseudo,
				change.previousRole, change.newRole)
			from RoleChange change
			left join Account author on author.id = change.authorId
			left join Account account on account.id = change.accountId
			order by change.changedAt desc""")
	List<RoleChangeView> findLatest(Pageable page);

}
