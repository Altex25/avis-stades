package fr.nomadesduballon.avisstades.users;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Draws six-digit one-time codes and computes the keyed hash under which they are stored. A plain hash would not
 * do: a million possible codes are tried in an instant against a copied database, whereas the key stays on the
 * server.
 */
@Component
class OneTimeCodes {

	static final int MINIMUM_KEY_LENGTH = 32;

	private static final String ALGORITHM = "HmacSHA256";

	private final SecureRandom random = new SecureRandom();

	private final SecretKeySpec key;

	OneTimeCodes(@Value("${app.security.one-time-code-key}") String key) {
		if (key == null || key.length() < MINIMUM_KEY_LENGTH) {
			throw new IllegalArgumentException(
					"app.security.one-time-code-key must hold at least " + MINIMUM_KEY_LENGTH + " characters");
		}
		this.key = new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), ALGORITHM);
	}

	String generate() {
		return "%06d".formatted(random.nextInt(1_000_000));
	}

	String hmac(String code) {
		try {
			Mac mac = Mac.getInstance(ALGORITHM);
			mac.init(key);
			return HexFormat.of().formatHex(mac.doFinal(code.getBytes(StandardCharsets.UTF_8)));
		}
		catch (GeneralSecurityException exception) {
			throw new IllegalStateException("HmacSHA256 is required by every Java platform", exception);
		}
	}

}
