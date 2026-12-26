package fr.nomadesduballon.avisstades.reviews;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Semaphore;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Reviews of a stadium: anyone reads them, an unknown stadium simply having none, and a signed-in account submits one.
 * The author is always the account of the session, whose identifier is the user name.
 */
@RestController
@RequestMapping("/api/stadiums/{stadiumId}/reviews")
class ReviewController {

	private static final int SUBMISSIONS_WITH_PHOTOS_AT_ONCE = 4;

	private final PublishedReviews reviews;

	private final ReviewPublishing publishing;

	private final Semaphore places = new Semaphore(SUBMISSIONS_WITH_PHOTOS_AT_ONCE);

	ReviewController(PublishedReviews reviews, ReviewPublishing publishing) {
		this.reviews = reviews;
		this.publishing = publishing;
	}

	@GetMapping
	ReviewPage list(@PathVariable UUID stadiumId, @RequestParam(defaultValue = "0") @Min(0) @Max(1000) int page) {
		return reviews.page(stadiumId, page);
	}

	@GetMapping("/{reviewId}")
	ReviewPage.Review one(@PathVariable UUID stadiumId, @PathVariable UUID reviewId) {
		return reviews.one(stadiumId, reviewId).orElseThrow(UnknownReviewException::new);
	}

	/**
	 * Leads to a whole photo of a published review, for a few minutes.
	 */
	@GetMapping("/{reviewId}/photos/{photoId}")
	ResponseEntity<Void> photo(@PathVariable UUID stadiumId, @PathVariable UUID reviewId, @PathVariable UUID photoId) {
		return ResponseEntity.status(HttpStatus.FOUND)
			.location(reviews.photo(stadiumId, reviewId, photoId).orElseThrow(UnknownReviewException::new))
			.build();
	}

	/**
	 * Publishes a review with its photos, one file for each entry of {@code photos}, in the same order. Files are read
	 * in memory for a few submissions at once only, and the others are refused without waiting: otherwise a burst would
	 * exhaust the memory and the threads of the whole application.
	 */
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	ResponseEntity<ReviewPage.Review> submitWithPhotos(@PathVariable UUID stadiumId,
			@RequestPart("review") ReviewSubmission submission,
			@RequestPart(name = "photos", required = false) List<MultipartFile> files, Authentication authentication)
			throws IOException {
		if (!places.tryAcquire()) {
			throw new TooManyUploadsException();
		}
		try {
			List<byte[]> photos = new ArrayList<>();
			for (MultipartFile file : files == null ? List.<MultipartFile>of() : files) {
				photos.add(file.getBytes());
			}
			return publish(stadiumId, submission, photos, authentication);
		}
		finally {
			places.release();
		}
	}

	/**
	 * Publishes a review: 201 when it is saved, 200 with the review already saved when it is sent again.
	 */
	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<ReviewPage.Review> submit(@PathVariable UUID stadiumId, @RequestBody ReviewSubmission submission,
			Authentication authentication) {
		return publish(stadiumId, submission, List.of(), authentication);
	}

	private ResponseEntity<ReviewPage.Review> publish(UUID stadiumId, ReviewSubmission submission, List<byte[]> photos,
			Authentication authentication) {
		ReviewPublishing.Publication publication = publishing.publish(UUID.fromString(authentication.getName()),
				stadiumId, submission, photos);
		return ResponseEntity.status(publication.created() ? HttpStatus.CREATED : HttpStatus.OK)
			.body(publication.review());
	}

}
