package fr.nomadesduballon.avisstades.photos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.ClassPathResource;

/**
 * Program that converts photos: the one shipped for the server, and its absence.
 */
@ExtendWith(OutputCaptureExtension.class)
class CwebpProgramTests {

	@Test
	void shipsTheExpectedProgram() throws IOException, NoSuchAlgorithmException {
		byte[] program = new ClassPathResource("cwebp/linux-x64/cwebp").getContentAsByteArray();

		assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(program)))
			.isEqualTo("5ac7ece6bdda1587f3c169ce74ab2734994f9d14e07fc5358208443c1b29edec");
	}

	@Test
	void keepsTheShippedProgramFromOtherAccounts() throws IOException {
		Path program = CwebpProgram.extract();

		assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(program))).isEqualTo("rwx------");
		assertThat(program).hasSize(4_948_928);
	}

	@Test
	void findsAProgramThatRuns() {
		assertThat(new CwebpProgram("cwebp").command()).isPresent();
	}

	@Test
	void startsWhenTheProgramDoesNotAnswer(@TempDir Path directory, CapturedOutput output) throws IOException {
		CwebpProgram program = new CwebpProgram(script(directory, "sleep 5"), "another-system", 1);

		assertThat(program.command()).isEmpty();
		assertThat(output).contains("photos cannot be converted");
	}

	@Test
	void tellsAKilledProgramFromARefusedPhoto(@TempDir Path directory, CapturedOutput output) throws IOException {
		String killed = script(directory, "[ \"$1\" = \"-version\" ] || kill -9 $$");

		assertThatExceptionOfType(PhotosUnavailableException.class)
			.isThrownBy(() -> new PhotoConverter(new CwebpProgram(killed, "another-system"), directory)
				.convert(JpegSamples.jpeg(20, 20), PhotoFormat.ILLUSTRATION));
		assertThat(output).contains("137");
	}

	private static String script(Path directory, String line) throws IOException {
		Path script = Files.writeString(directory.resolve("fake-cwebp"), "#!/bin/sh\n" + line + "\n");
		assertThat(script.toFile().setExecutable(true)).isTrue();
		return script.toString();
	}

	@Test
	void startsWithoutConverter(@TempDir Path workspace, CapturedOutput output) {
		CwebpProgram program = new CwebpProgram("absent-program", "another-system");

		assertThat(program.command()).isEmpty();
		assertThat(output).contains("photos cannot be converted");
		assertThatExceptionOfType(PhotosUnavailableException.class)
			.isThrownBy(() -> new PhotoConverter(program, workspace).convert(JpegSamples.jpeg(20, 20), PhotoFormat.ILLUSTRATION));
	}

}
