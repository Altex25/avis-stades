package fr.nomadesduballon.avisstades.moderation;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Entry point of the moderation workspace, empty until report handling arrives; reaching it proves that the session
 * of a moderator or an administrator has been confirmed with a one-time code.
 */
@RestController
class ModerationWorkspaceController {

	@GetMapping("/api/moderation/workspace")
	Map<String, Object> workspace() {
		return Map.of();
	}

}
