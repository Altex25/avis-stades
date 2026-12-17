package fr.nomadesduballon.avisstades.users;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import fr.nomadesduballon.avisstades.users.AccountRoles.ChangedRole;

/**
 * Role management by administrators, whose sessions the security rules have confirmed with a one-time code. An
 * account is found by its exact address or by the start of its pseudo, and only verified accounts are shown, always
 * with a masked address. Changes are logged with the identifiers of both accounts and the client address, never an
 * e-mail address.
 */
@RestController
@RequestMapping("/api/admin")
class AdminAccountsController {

	private static final int SEARCH_LIMIT = 20;

	private static final int LATEST_CHANGES = 10;

	private static final Logger LOGGER = LoggerFactory.getLogger(AdminAccountsController.class);

	private final AccountRoles accountRoles;

	private final AccountRepository accounts;

	private final RoleChangeRepository roleChanges;

	AdminAccountsController(AccountRoles accountRoles, AccountRepository accounts, RoleChangeRepository roleChanges) {
		this.accountRoles = accountRoles;
		this.accounts = accounts;
		this.roleChanges = roleChanges;
	}

	@GetMapping("/accounts")
	@Transactional(readOnly = true)
	List<AdminAccountView> search(@RequestParam @NotBlank String query) {
		String typed = query.strip();
		if (typed.contains("@")) {
			return accounts.findVerifiedByNormalizedEmail(Account.normalizeEmail(typed))
				.map(AdminAccountView::of)
				.stream()
				.toList();
		}
		String prefix = typed.toLowerCase(Locale.ROOT)
			.replace("\\", "\\\\")
			.replace("%", "\\%")
			.replace("_", "\\_");
		return accounts.findVerifiedByPseudoPrefix(prefix, PageRequest.ofSize(SEARCH_LIMIT))
			.stream()
			.map(AdminAccountView::of)
			.toList();
	}

	@GetMapping("/accounts/{id}")
	@Transactional(readOnly = true)
	AdminAccountView account(@PathVariable UUID id) {
		return accounts.findById(id)
			.filter(Account::isVerified)
			.map(AdminAccountView::of)
			.orElseThrow(AccountNotFoundException::new);
	}

	@GetMapping("/team")
	@Transactional(readOnly = true)
	List<AdminAccountView> team() {
		return accounts.findTeam()
			.stream()
			.map(AdminAccountView::of)
			.sorted(Comparator.comparing((AdminAccountView account) -> account.role() != AccountRole.ADMIN)
				.thenComparing(account -> account.pseudo().toLowerCase(Locale.ROOT)))
			.toList();
	}

	@GetMapping("/role-changes")
	List<RoleChangeView> roleChanges() {
		return roleChanges.findLatest(PageRequest.ofSize(LATEST_CHANGES));
	}

	@PutMapping("/accounts/{id}/role")
	AdminAccountView changeRole(@PathVariable UUID id, @Valid @RequestBody RoleForm form,
			Authentication authentication, HttpServletRequest http) {
		SignedInAccount author = (SignedInAccount) authentication.getPrincipal();
		ChangedRole changed = accountRoles.change(id, form.role(), author.id());
		if (changed.changed()) {
			LOGGER.info("Role of account {} changed from {} to {} by {} from {}", id, changed.previousRole(),
					form.role(), author.id(), http.getRemoteAddr());
		}
		return changed.account();
	}

	/**
	 * Role chosen by the administrator.
	 *
	 * @param role new role of the account
	 */
	record RoleForm(@NotNull AccountRole role) {
	}

}
