package fr.nomadesduballon.avisstades.stadiums;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;

import fr.nomadesduballon.avisstades.PlainText;
import fr.nomadesduballon.avisstades.stadiums.InvalidStadiumPhotoException.FieldError;

/**
 * Checked credit of a stadium photo, and its framing.
 *
 * @param author who took the photo
 * @param licence right to publish it
 * @param source page where it was found, or null when the licence does not require it
 * @param framing part of the photo that stays visible
 */
record PhotoCredit(String author, PhotoLicence licence, String source, PhotoFraming framing) {

	private static final int LONGEST_AUTHOR = 100;

	private static final int LONGEST_SOURCE = 500;

	/**
	 * Checks a submission.
	 * @throws InvalidStadiumPhotoException with every invalid field
	 */
	static PhotoCredit of(StadiumPhotoSubmission submission) {
		List<FieldError> errors = errorsOf(submission);
		if (!errors.isEmpty()) {
			throw new InvalidStadiumPhotoException(errors);
		}
		return new PhotoCredit(PlainText.clean(submission.author()), submission.licence(),
				PlainText.clean(submission.source()),
				submission.framing() == null ? PhotoFraming.MIDDLE : submission.framing());
	}

	/**
	 * Every invalid field of a submission.
	 */
	static List<FieldError> errorsOf(StadiumPhotoSubmission submission) {
		List<FieldError> errors = new ArrayList<>();
		String author = PlainText.clean(submission.author());
		if (author == null) {
			errors.add(new FieldError("author", "required"));
		}
		else if (!PlainText.isStorable(author) || author.contains("\n") || author.contains("\t")) {
			errors.add(new FieldError("author", "invalid"));
		}
		else if (author.codePointCount(0, author.length()) > LONGEST_AUTHOR) {
			errors.add(new FieldError("author", "too-long"));
		}
		if (submission.licence() == null) {
			errors.add(new FieldError("licence", "required"));
		}
		String source = PlainText.clean(submission.source());
		if (source == null) {
			if (submission.licence() != null && submission.licence().isSourceRequired()) {
				errors.add(new FieldError("source", "required"));
			}
		}
		else if (source.length() > LONGEST_SOURCE) {
			errors.add(new FieldError("source", "too-long"));
		}
		else if (!isPage(source)) {
			errors.add(new FieldError("source", "invalid"));
		}
		return errors;
	}

	/**
	 * Whether a visitor can safely be led there: a secure address, without credentials that would disguise it.
	 */
	private static boolean isPage(String source) {
		if (!PlainText.isStorable(source)) {
			return false;
		}
		try {
			URI address = new URI(source);
			return "https".equalsIgnoreCase(address.getScheme()) && address.getHost() != null
					&& address.getUserInfo() == null;
		}
		catch (URISyntaxException ex) {
			return false;
		}
	}

}
