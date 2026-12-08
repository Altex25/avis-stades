package fr.nomadesduballon.avisstades.users;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Entry point of the administration workspace, empty until role management arrives (US15); reaching it proves that
 * the session of an administrator has been confirmed with a one-time code.
 */
@RestController
class AdminWorkspaceController {

	@GetMapping("/api/admin/workspace")
	Map<String, Object> workspace() {
		return Map.of();
	}

}
