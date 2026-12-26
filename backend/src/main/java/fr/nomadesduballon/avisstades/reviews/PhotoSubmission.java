package fr.nomadesduballon.avisstades.reviews;

/**
 * What an author says about a photo, before any check. The files come in the same order.
 *
 * @param description what can be seen, for people who do not see the photo
 * @param decorative whether the photo needs no description; a description is then ignored; may be missing
 */
record PhotoSubmission(String description, Boolean decorative) {
}
