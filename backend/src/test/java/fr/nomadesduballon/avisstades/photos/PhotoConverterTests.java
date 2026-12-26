package fr.nomadesduballon.avisstades.photos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import fr.nomadesduballon.avisstades.photos.PhotoConverter.ConvertedPhoto;

/**
 * Conversion of photos with the real program.
 */
class PhotoConverterTests {

	@TempDir
	Path workspace;

	private PhotoConverter converter() {
		return new PhotoConverter(new CwebpProgram("cwebp"), workspace);
	}

	@Test
	void removesThePositionOfAPhoto() {
		byte[] photo = JpegSamples.withPosition(JpegSamples.jpeg(800, 600));
		assertThat(text(photo)).contains("Exif");

		ConvertedPhoto converted = converter().convert(photo, PhotoFormat.ILLUSTRATION);

		for (byte[] file : new byte[][] { converted.small(), converted.large() }) {
			assertThat(text(file)).startsWith("RIFF").contains("WEBP").doesNotContain("Exif", "EXIF", "XMP");
		}
	}

	@Test
	void givesTwoSizes() {
		ConvertedPhoto landscape = converter().convert(JpegSamples.jpeg(1600, 1200), PhotoFormat.ILLUSTRATION);
		assertThat(size(landscape.large())).containsExactly(1600, 1200);
		assertThat(size(landscape.small())).containsExactly(400, 300);
		assertThat(landscape.width()).isEqualTo(1600);
		assertThat(landscape.height()).isEqualTo(1200);
		assertThat(size(converter().convert(JpegSamples.jpeg(900, 1600), PhotoFormat.ILLUSTRATION).small())).containsExactly(225, 400);
		assertThat(size(converter().convert(JpegSamples.jpeg(200, 100), PhotoFormat.ILLUSTRATION).small())).containsExactly(200, 100);
	}

	static Stream<byte[]> notPhotos() {
		return Stream.of(new byte[0], "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8),
				JpegSamples.png(20, 20), new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0, 0 },
				Arrays.copyOf(JpegSamples.jpeg(800, 600), 300));
	}

	@ParameterizedTest
	@MethodSource("notPhotos")
	void refusesWhatIsNotAJpeg(byte[] file) {
		assertThatExceptionOfType(InvalidPhotoException.class).isThrownBy(() -> converter().convert(file, PhotoFormat.ILLUSTRATION))
			.extracting(InvalidPhotoException::code)
			.isEqualTo("invalid");
	}

	@Test
	void refusesAPhotoThatIsTooLarge() {
		PhotoConverter withoutProgram = new PhotoConverter(new CwebpProgram("absent-program"), workspace);
		for (byte[] photo : new byte[][] { JpegSamples.jpeg(1601, 10), JpegSamples.jpeg(10, 1601),
				Arrays.copyOf(JpegSamples.jpeg(10, 10), 2 * 1024 * 1024 + 1) }) {
			assertThatExceptionOfType(InvalidPhotoException.class).isThrownBy(() -> withoutProgram.convert(photo, PhotoFormat.ILLUSTRATION))
				.extracting(InvalidPhotoException::code)
				.isEqualTo("too-large");
		}
	}

	@Test
	void givesTheSizesOfABanner() {
		ConvertedPhoto banner = converter().convert(JpegSamples.jpeg(1600, 1200), PhotoFormat.BANNER);

		assertThat(size(banner.large())).containsExactly(1600, 1200);
		assertThat(size(banner.small())).containsExactly(800, 600);
	}

	@ParameterizedTest
	@CsvSource({ "1199, 800, too-small", "1200, 1200, not-landscape", "1200, 1600, not-landscape",
			"300, 300, not-landscape" })
	void refusesAPhotoThatDoesNotSuitABanner(int width, int height, String code) {
		PhotoConverter withoutProgram = new PhotoConverter(new CwebpProgram("absent-program"), workspace);

		assertThatExceptionOfType(InvalidPhotoException.class)
			.isThrownBy(() -> withoutProgram.convert(JpegSamples.jpeg(width, height), PhotoFormat.BANNER))
			.extracting(InvalidPhotoException::code)
			.isEqualTo(code);
	}

	@Test
	void leavesNoTemporaryFile() throws IOException {
		converter().convert(JpegSamples.jpeg(20, 20), PhotoFormat.ILLUSTRATION);
		assertThatExceptionOfType(InvalidPhotoException.class)
			.isThrownBy(() -> converter()
				.convert(Arrays.copyOf(JpegSamples.jpeg(800, 600), 300), PhotoFormat.ILLUSTRATION));

		try (Stream<Path> left = Files.list(workspace)) {
			assertThat(left).isEmpty();
		}
	}

	private static String text(byte[] file) {
		return new String(file, StandardCharsets.ISO_8859_1);
	}

	/**
	 * Width and height written in the header of a lossy WebP file.
	 */
	private static int[] size(byte[] webp) {
		assertThat(text(webp).substring(12, 16)).isEqualTo("VP8 ");
		return new int[] { (webp[26] & 0xFF) | (webp[27] & 0x3F) << 8, (webp[28] & 0xFF) | (webp[29] & 0x3F) << 8 };
	}

}
