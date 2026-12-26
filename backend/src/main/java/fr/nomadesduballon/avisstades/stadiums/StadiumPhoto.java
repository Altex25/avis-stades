package fr.nomadesduballon.avisstades.stadiums;

import java.net.URI;

/**
 * Photo of a stadium as anyone can see it, with its credit.
 *
 * @param small address of the version for phones, valid for an hour, or null when no storage is set up
 * @param large address of the version for wide screens, valid for an hour, or null when no storage is set up
 * @param framing part of the photo that stays visible when a banner cuts it
 * @param author who took the photo
 * @param licence right to publish it
 * @param source page where it was found, or null
 */
record StadiumPhoto(URI small, URI large, PhotoFraming framing, String author, PhotoLicence licence, String source) {
}
