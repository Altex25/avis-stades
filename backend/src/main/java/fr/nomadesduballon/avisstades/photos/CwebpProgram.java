package fr.nomadesduballon.avisstades.photos;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Finds the program that writes WebP files: the one shipped with the application on Linux x64, otherwise the one of the
 * system. Without it, the application starts all the same, and only photos are refused.
 */
@Component
class CwebpProgram {

	private static final Logger LOGGER = LoggerFactory.getLogger(CwebpProgram.class);

	private static final int STOPPED_BY_THE_SYSTEM = 128;

	private final String command;

	@Autowired
	CwebpProgram(@Value("${app.photos.cwebp}") String installed) {
		this(installed, System.getProperty("os.name") + "-" + System.getProperty("os.arch"));
	}

	CwebpProgram(String installed, String system) {
		this(installed, system, 5);
	}

	CwebpProgram(String installed, String system, int seconds) {
		String found = null;
		try {
			String candidate = "Linux-amd64".equals(system) ? extract().toString() : installed;
			if (run(List.of(candidate, "-version"), seconds) == 0) {
				found = candidate;
			}
			else {
				LOGGER.error("cwebp does not run: photos cannot be converted");
			}
		}
		catch (IOException | PhotosUnavailableException ex) {
			LOGGER.error("cwebp does not start: photos cannot be converted", ex);
		}
		this.command = found;
	}

	/**
	 * Name or path of the program, absent when it does not run here.
	 */
	Optional<String> command() {
		return Optional.ofNullable(command);
	}

	/**
	 * Runs a command without a shell and ignores what it prints.
	 * @return its exit code, 0 when it succeeded
	 * @throws PhotosUnavailableException when it takes too long, or when the system stopped it, for lack of memory for
	 * instance
	 */
	static int run(List<String> command, int seconds) throws IOException {
		Process process = new ProcessBuilder(command).redirectErrorStream(true)
			.redirectOutput(ProcessBuilder.Redirect.DISCARD)
			.start();
		try {
			if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
				throw new PhotosUnavailableException("cwebp takes too long");
			}
			if (process.exitValue() >= STOPPED_BY_THE_SYSTEM) {
				throw new PhotosUnavailableException("cwebp was stopped, code " + process.exitValue());
			}
			return process.exitValue();
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new PhotosUnavailableException("Conversion interrupted", ex);
		}
		finally {
			process.destroyForcibly();
		}
	}

	/**
	 * Copies the shipped program to a new file that only the account of the application can read, change or run.
	 */
	static Path extract() throws IOException {
		Path program = Files.createTempFile("cwebp-", "",
				PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
		program.toFile().deleteOnExit();
		return Files.write(program, new ClassPathResource("cwebp/linux-x64/cwebp").getContentAsByteArray());
	}

}
