package fr.nomadesduballon.avisstades.stadiums;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.EnumSource.Mode;
import org.junit.jupiter.params.provider.ValueSource;

import fr.nomadesduballon.avisstades.stadiums.InvalidStadiumPhotoException.FieldError;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * Rules on the credit of a stadium photo.
 */
class PhotoCreditTests {

	private static final String SOURCE = "https://commons.wikimedia.org/wiki/File:Stade_Félix-Bollaert_(Lens).jpg";

	@Test
	void keepsACompleteCredit() {
		PhotoCredit credit = PhotoCredit
			.of(new StadiumPhotoSubmission("  Marie Dupont ", PhotoLicence.CC_BY_SA_4_0, " " + SOURCE + " ", PhotoFraming.TOP));

		assertThat(credit)
			.isEqualTo(new PhotoCredit("Marie Dupont", PhotoLicence.CC_BY_SA_4_0, SOURCE, PhotoFraming.TOP));
	}

	@Test
	void keepsTheMiddleUnlessSaidOtherwise() {
		PhotoCredit credit = PhotoCredit.of(new StadiumPhotoSubmission("Marie", PhotoLicence.ASSOCIATION, " ", null));

		assertThat(credit).isEqualTo(new PhotoCredit("Marie", PhotoLicence.ASSOCIATION, null, PhotoFraming.MIDDLE));
	}

	@Test
	void listsEveryMissingField() {
		assertThat(errors(" ", null, null)).containsExactly(new FieldError("author", "required"),
				new FieldError("licence", "required"));
	}

	@Test
	void limitsTheAuthor() {
		assertThat(PhotoCredit.of(submission("é".repeat(100), PhotoLicence.PERMISSION, null)).author()).hasSize(100);
		assertThat(errors("é".repeat(101), PhotoLicence.PERMISSION, null))
			.containsExactly(new FieldError("author", "too-long"));
		for (String author : List.of("Marie\u0000", "Marie\nDupont", "Marie\tDupont", "Marie\uD83D")) {
			assertThat(errors(author, PhotoLicence.PERMISSION, null))
				.containsExactly(new FieldError("author", "invalid"));
		}
	}

	@ParameterizedTest
	@EnumSource(names = { "ASSOCIATION", "PERMISSION" }, mode = Mode.EXCLUDE)
	void requiresTheSourceOfAFreePhoto(PhotoLicence licence) {
		assertThat(errors("Marie", licence, null)).containsExactly(new FieldError("source", "required"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "http://example.org/photo", "javascript:alert(1)", "data:text/html,x", "//example.org/a",
			"https:///photo", "https://", "https://user@example.org/", "https://example.org/a b",
			"https://example.org/\"onclick", "commons.wikimedia.org", "https://example.org/\uD83D" })
	void refusesASourceThatIsNotASafeAddress(String source) {
		assertThat(errors("Marie", PhotoLicence.PERMISSION, source))
			.containsExactly(new FieldError("source", "invalid"));
	}

	@Test
	void limitsTheSource() {
		String longest = "https://example.org/" + "a".repeat(480);

		assertThat(PhotoCredit.of(submission("Marie", PhotoLicence.CC0, longest)).source()).hasSize(500);
		assertThat(errors("Marie", PhotoLicence.CC0, longest + "a"))
			.containsExactly(new FieldError("source", "too-long"));
	}

	private static StadiumPhotoSubmission submission(String author, PhotoLicence licence, String source) {
		return new StadiumPhotoSubmission(author, licence, source, PhotoFraming.MIDDLE);
	}

	private static List<FieldError> errors(String author, PhotoLicence licence, String source) {
		return catchThrowableOfType(InvalidStadiumPhotoException.class,
				() -> PhotoCredit.of(submission(author, licence, source)))
			.errors();
	}

}
