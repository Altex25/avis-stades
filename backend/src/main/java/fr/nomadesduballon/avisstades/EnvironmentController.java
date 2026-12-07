package fr.nomadesduballon.avisstades;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tells the PWA which environment it runs in, so that a test environment shows a warning banner.
 */
@RestController
class EnvironmentController {

	private final String name;

	EnvironmentController(@Value("${app.environment.name:}") String name) {
		this.name = name;
	}

	@GetMapping("/api/environment")
	EnvironmentDescription environment() {
		return new EnvironmentDescription(name.isBlank() ? null : name);
	}

	/**
	 * Environment the application runs in.
	 *
	 * @param name name of a test environment, such as {@code recette}, or {@code null} in production
	 */
	record EnvironmentDescription(String name) {
	}

}
