package fr.nomadesduballon.avisstades.photos;

/**
 * What a photo must be, and the size of its small version. The large one keeps the size that was received.
 *
 * @param smallSide longest side of the small version, in pixels
 * @param smallestWidth width below which the photo is refused, in pixels
 * @param landscape whether the photo must be wider than it is high
 */
public record PhotoFormat(int smallSide, int smallestWidth, boolean landscape) {

	/**
	 * Photo that comes with a text: any shape, with a thumbnail.
	 */
	public static final PhotoFormat ILLUSTRATION = new PhotoFormat(400, 0, false);

	/**
	 * Photo that fills the width of a page: the small version is meant for phones.
	 */
	public static final PhotoFormat BANNER = new PhotoFormat(800, 1200, true);

}
