package fr.nomadesduballon.avisstades.stadiums;

import java.util.List;

import jakarta.validation.constraints.Size;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public read access to the stadium catalogue.
 */
@RestController
@RequestMapping("/api/stadiums")
class StadiumController {

	private final StadiumCatalogue catalogue;

	StadiumController(StadiumCatalogue catalogue) {
		this.catalogue = catalogue;
	}

	@GetMapping
	List<StadiumSummary> list(@RequestParam(required = false) @Size(max = 100) String q) {
		return q == null || q.isBlank() ? catalogue.all() : catalogue.search(q);
	}

	@GetMapping("/{slug}")
	StadiumDetails stadium(@PathVariable String slug) {
		return catalogue.find(slug).orElseThrow(StadiumNotFoundException::new);
	}

}
