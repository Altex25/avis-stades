package fr.nomadesduballon.avisstades.users;

import java.nio.charset.StandardCharsets;

/**
 * Password rule derived from the CNIL recommendation of 2022 (deliberation 2022-100): at least 12 characters mixing
 * upper case, lower case, digits and special characters, or at least 14 characters mixing upper case, lower case
 * and digits, or a passphrase of at least 20 characters with at least 8 different characters. A password is
 * limited to 72 bytes in UTF-8, the length that bcrypt takes into account.
 */
final class PasswordPolicy {

	static final int MAXIMUM_BYTES = 72;

	private PasswordPolicy() {
	}

	static boolean isTooLong(String password) {
		return password.getBytes(StandardCharsets.UTF_8).length > MAXIMUM_BYTES;
	}

	static boolean isStrong(String password) {
		if (password == null || isTooLong(password)) {
			return false;
		}
		int length = password.codePointCount(0, password.length());
		boolean upper = password.codePoints().anyMatch(Character::isUpperCase);
		boolean lower = password.codePoints().anyMatch(Character::isLowerCase);
		boolean digit = password.codePoints().anyMatch(Character::isDigit);
		boolean special = password.codePoints().anyMatch(c -> !Character.isLetterOrDigit(c));
		long distinct = password.codePoints().distinct().count();
		return (length >= 12 && upper && lower && digit && special) || (length >= 14 && upper && lower && digit)
				|| (length >= 20 && distinct >= 8);
	}

}
