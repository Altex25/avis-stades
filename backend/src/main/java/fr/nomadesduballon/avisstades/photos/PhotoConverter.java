package fr.nomadesduballon.avisstades.photos;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Semaphore;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;

/**
 * Turns a JPEG into two WebP files without any metadata, position included. The size is read in the header, before
 * anything is decoded, and one photo is converted at a time: the server has little memory.
 */
@Component
class PhotoConverter {

	private static final Logger LOGGER = LoggerFactory.getLogger(PhotoConverter.class);

	private static final int LARGEST_FILE = 2 * 1024 * 1024;

	private static final int LARGEST_SIDE = 1600;

	private static final int LONGEST_SECONDS = 10;

	private final CwebpProgram program;

	private final Path workspace;

	private final Semaphore turn = new Semaphore(1, true);

	@Autowired
	PhotoConverter(CwebpProgram program) {
		this(program, Path.of(System.getProperty("java.io.tmpdir")));
	}

	PhotoConverter(CwebpProgram program, Path workspace) {
		this.program = program;
		this.workspace = workspace;
	}

	/**
	 * Converts a photo.
	 * @throws InvalidPhotoException when it is not a JPEG within the limits, or does not suit the format
	 * @throws PhotosUnavailableException when nothing can be converted for now
	 */
	ConvertedPhoto convert(byte[] jpeg, PhotoFormat format) {
		if (jpeg.length > LARGEST_FILE) {
			throw new InvalidPhotoException("too-large");
		}
		int[] size = sizeOf(jpeg);
		int width = size[0];
		int height = size[1];
		if (width > LARGEST_SIDE || height > LARGEST_SIDE) {
			throw new InvalidPhotoException("too-large");
		}
		if (format.landscape() && width <= height) {
			throw new InvalidPhotoException("not-landscape");
		}
		if (width < format.smallestWidth()) {
			throw new InvalidPhotoException("too-small");
		}
		String command = program.command().orElseThrow(() -> new PhotosUnavailableException("cwebp is missing"));
		turn.acquireUninterruptibly();
		try {
			return convert(jpeg, command, width, height, String.valueOf(format.smallSide()));
		}
		finally {
			turn.release();
		}
	}

	private ConvertedPhoto convert(byte[] jpeg, String command, int width, int height, String smallSide) {
		Path directory = null;
		try {
			directory = Files.createTempDirectory(workspace, "photo-");
			Path source = Files.write(directory.resolve("source.jpg"), jpeg);
			List<String> reduction = Math.max(width, height) <= Integer.parseInt(smallSide) ? List.of() : width >= height
					? List.of("-resize", smallSide, "0")
					: List.of("-resize", "0", smallSide);
			return new ConvertedPhoto(write(command, reduction, source, directory.resolve("small.webp")),
					write(command, List.of(), source, directory.resolve("large.webp")), width, height);
		}
		catch (IOException ex) {
			throw new PhotosUnavailableException("A photo could not be converted", ex);
		}
		finally {
			delete(directory);
		}
	}

	private static byte[] write(String program, List<String> options, Path source, Path target) throws IOException {
		List<String> command = new ArrayList<>(List.of(program, "-quiet", "-metadata", "none", "-q", "75"));
		command.addAll(options);
		command.addAll(List.of(source.toString(), "-o", target.toString()));
		int code;
		try {
			code = CwebpProgram.run(command, LONGEST_SECONDS);
		}
		catch (PhotosUnavailableException ex) {
			LOGGER.error("Conversion stopped: {}", ex.getMessage());
			throw ex;
		}
		if (code != 0) {
			LOGGER.warn("Photo refused by cwebp, code {}", code);
			throw new InvalidPhotoException("invalid");
		}
		return Files.readAllBytes(target);
	}

	private static int[] sizeOf(byte[] jpeg) {
		if (jpeg.length < 3 || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8 || (jpeg[2] & 0xFF) != 0xFF) {
			throw new InvalidPhotoException("invalid");
		}
		ImageReader reader = ImageIO.getImageReadersByFormatName("jpeg").next();
		try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(jpeg))) {
			reader.setInput(input, true, true);
			return new int[] { reader.getWidth(0), reader.getHeight(0) };
		}
		catch (IOException | RuntimeException ex) {
			throw new InvalidPhotoException("invalid");
		}
		finally {
			reader.dispose();
		}
	}

	private static void delete(Path directory) {
		if (directory != null) {
			FileSystemUtils.deleteRecursively(directory.toFile());
		}
	}

	/**
	 * Photo ready to be stored.
	 */
	static final class ConvertedPhoto {

		private final byte[] small;

		private final byte[] large;

		private final int width;

		private final int height;

		ConvertedPhoto(byte[] small, byte[] large, int width, int height) {
			this.small = small;
			this.large = large;
			this.width = width;
			this.height = height;
		}

		/**
		 * Reduced photo, whose longest side is the one the format asks for, at most.
		 */
		byte[] small() {
			return small;
		}

		/**
		 * Photo at the size it was received.
		 */
		byte[] large() {
			return large;
		}

		/**
		 * Width of the large file.
		 */
		int width() {
			return width;
		}

		/**
		 * Height of the large file.
		 */
		int height() {
			return height;
		}

	}

}
