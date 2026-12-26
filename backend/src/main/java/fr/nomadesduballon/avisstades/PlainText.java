package fr.nomadesduballon.avisstades;

/**
 * Texts typed by users, kept and shown as plain text by every module.
 */
public final class PlainText {

	private PlainText() {
	}

	/**
	 * Removes the spaces around a text and gives every line the same ending; a blank text becomes null.
	 */
	public static String clean(String text) {
		if (text == null) {
			return null;
		}
		String cleaned = text.replace("\r\n", "\n").strip();
		return cleaned.isEmpty() ? null : cleaned;
	}

	/**
	 * Whether the database can store a text: no half of a surrogate pair, and no control character other than line
	 * feeds and tabulations.
	 */
	public static boolean isStorable(String text) {
		return text.codePoints()
			.noneMatch(codePoint -> Character.getType(codePoint) == Character.SURROGATE
					|| (Character.isISOControl(codePoint) && codePoint != '\n' && codePoint != '\t'));
	}

}
