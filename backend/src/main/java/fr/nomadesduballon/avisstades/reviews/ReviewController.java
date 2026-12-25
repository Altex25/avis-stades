package fr.nomadesduballon.avisstades.reviews;

import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public read access to the reviews of a stadium. An unknown stadium simply has none.
 */
@RestController
@RequestMapping("/api/stadiums/{stadiumId}/reviews")
class ReviewController {

	private final PublishedReviews reviews;

	ReviewController(PublishedReviews reviews) {
		this.reviews = reviews;
	}

	@GetMapping
	ReviewPage list(@PathVariable UUID stadiumId, @RequestParam(defaultValue = "0") @Min(0) @Max(1000) int page) {
		return reviews.page(stadiumId, page);
	}

}
