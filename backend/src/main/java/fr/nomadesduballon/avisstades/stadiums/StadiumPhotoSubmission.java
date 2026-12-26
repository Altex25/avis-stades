package fr.nomadesduballon.avisstades.stadiums;

/**
 * What an administrator says about a stadium photo, before any check: everything may be missing.
 *
 * @param author who took the photo
 * @param licence right to publish it
 * @param source page where it was found
 * @param framing part of the photo that must stay visible
 */
record StadiumPhotoSubmission(String author, PhotoLicence licence, String source, PhotoFraming framing) {
}
