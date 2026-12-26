package fr.nomadesduballon.avisstades.stadiums;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;

import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import fr.nomadesduballon.avisstades.users.AccountPseudos;

/**
 * Stadiums for the administrators, whose sessions the security rules have confirmed with a one-time code. The author
 * of a change is always the account of the session, whose identifier is the user name.
 */
@RestController
@RequestMapping("/api/admin/stadiums")
class AdminStadiumsController {

	private final StadiumCatalogue catalogue;

	private final StadiumPhotos photos;

	private final StadiumPhotoEditing editing;

	private final AccountPseudos accounts;

	private final Semaphore place = new Semaphore(1);

	AdminStadiumsController(StadiumCatalogue catalogue, StadiumPhotos photos, StadiumPhotoEditing editing,
			AccountPseudos accounts) {
		this.catalogue = catalogue;
		this.photos = photos;
		this.editing = editing;
		this.accounts = accounts;
	}

	@GetMapping
	AdminStadiumList list(@RequestParam(required = false) @Size(max = 100) String q) {
		Set<UUID> withPhoto = photos.stadiums();
		List<StadiumSummary> found = q == null || q.isBlank() ? catalogue.all() : catalogue.search(q);
		return new AdminStadiumList(catalogue.count(), withPhoto.size(),
				found.stream().map(stadium -> AdminStadiumList.Item.of(stadium, withPhoto)).toList());
	}

	@GetMapping("/{slug}")
	AdminStadiumView stadium(@PathVariable String slug) {
		return view(find(slug));
	}

	/**
	 * Saves the credit of a photo, with a new file or for the current one. One file is read in memory at a time, and
	 * another one is refused without waiting: the server has little memory.
	 */
	@PutMapping(path = "/{slug}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	AdminStadiumView savePhoto(@PathVariable String slug, @RequestPart("credit") StadiumPhotoSubmission credit,
			@RequestPart(name = "photo", required = false) MultipartFile file, Authentication authentication)
			throws IOException {
		StadiumDetails stadium = find(slug);
		if (!place.tryAcquire()) {
			throw new StadiumPhotoBusyException();
		}
		try {
			editing.save(stadium.id(), credit, file == null ? null : file.getBytes(), accountOf(authentication));
		}
		finally {
			place.release();
		}
		return view(find(slug));
	}

	@DeleteMapping("/{slug}/photo")
	AdminStadiumView removePhoto(@PathVariable String slug, Authentication authentication) {
		editing.remove(find(slug).id(), accountOf(authentication));
		return view(find(slug));
	}

	private StadiumDetails find(String slug) {
		return catalogue.find(slug).orElseThrow(StadiumNotFoundException::new);
	}

	private AdminStadiumView view(StadiumDetails stadium) {
		return new AdminStadiumView(stadium.slug(), stadium.name(), stadium.city(), stadium.country(), stadium.photo(),
				photos.lastChange(stadium.id()).map(this::change).orElse(null));
	}

	private AdminStadiumView.Change change(StadiumPhotoChange change) {
		String pseudo = change.authorId() == null ? null
				: accounts.of(List.of(change.authorId())).get(change.authorId());
		return new AdminStadiumView.Change(change.action(), change.changedAt(), pseudo);
	}

	private static UUID accountOf(Authentication authentication) {
		return UUID.fromString(authentication.getName());
	}

}
