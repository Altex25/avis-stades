package fr.nomadesduballon.avisstades.photos;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import javax.imageio.ImageIO;

/**
 * Photos drawn for the tests.
 */
public final class JpegSamples {

	private JpegSamples() {
	}

	public static byte[] jpeg(int width, int height) {
		return draw(width, height, "jpg");
	}

	public static byte[] png(int width, int height) {
		return draw(width, height, "png");
	}

	/**
	 * Photo as a phone writes it, with the place where it was taken: 50° 25' 58" N, 2° 48' 53" E.
	 */
	public static byte[] withPosition(byte[] jpeg) {
		ByteBuffer exif = ByteBuffer.allocate(4 + 6 + 8 + 2 + 12 + 4 + 2 + 48 + 4 + 48);
		exif.putShort((short) 0xFFE1).putShort((short) (exif.capacity() - 2));
		exif.put("Exif\0\0".getBytes(StandardCharsets.US_ASCII));
		exif.order(ByteOrder.LITTLE_ENDIAN).put((byte) 'I').put((byte) 'I').putShort((short) 42).putInt(8);
		exif.putShort((short) 1).putShort((short) 0x8825).putShort((short) 4).putInt(1).putInt(26).putInt(0);
		exif.putShort((short) 4);
		exif.putShort((short) 1).putShort((short) 2).putInt(2).put(new byte[] { 'N', 0, 0, 0 });
		exif.putShort((short) 2).putShort((short) 5).putInt(3).putInt(80);
		exif.putShort((short) 3).putShort((short) 2).putInt(2).put(new byte[] { 'E', 0, 0, 0 });
		exif.putShort((short) 4).putShort((short) 5).putInt(3).putInt(104);
		exif.putInt(0);
		for (int part : new int[] { 50, 25, 58, 2, 48, 53 }) {
			exif.putInt(part).putInt(1);
		}
		return ByteBuffer.allocate(jpeg.length + exif.capacity())
			.put(jpeg, 0, 2)
			.put(exif.array())
			.put(jpeg, 2, jpeg.length - 2)
			.array();
	}

	private static byte[] draw(int width, int height, String format) {
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D brush = image.createGraphics();
		for (int band = 0; band < 20; band++) {
			brush.setColor(new Color(40 + band * 10, 120, 220 - band * 8));
			brush.fillRect(band * width / 20, 0, width / 20 + 1, height);
		}
		brush.dispose();
		ByteArrayOutputStream file = new ByteArrayOutputStream();
		try {
			ImageIO.write(image, format, file);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		return file.toByteArray();
	}

}
