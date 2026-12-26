package fr.nomadesduballon.avisstades.photos;

/**
 * Photos cannot be converted or stored for now. The same request may succeed later.
 */
public class PhotosUnavailableException extends RuntimeException {

	PhotosUnavailableException(String message) {
		super(message);
	}

	PhotosUnavailableException(String message, Throwable cause) {
		super(message, cause);
	}

}
