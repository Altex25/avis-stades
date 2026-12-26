import { Injectable } from '@angular/core';

/** Why a file cannot become a photo; the last two only concern banners. */
export class PhotoRefusal extends Error {
  constructor(
    readonly reason: 'wrong-type' | 'too-heavy' | 'unreadable' | 'not-landscape' | 'too-small',
  ) {
    super(reason);
  }
}

export const ACCEPTED_TYPES = ['image/jpeg', 'image/png', 'image/webp'];

const HEAVIEST_FILE = 10 * 1024 * 1024;
const HEAVIEST_RESULT = 2 * 1024 * 1024;
const LARGEST_SIDE = 1600;
const NARROWEST_BANNER = 1200;

/**
 * Reduces photos on the device of the author: they are redrawn as a JPEG of 1600 pixels at most, upright, and nothing
 * else of the file is kept, its position included.
 */
@Injectable({ providedIn: 'root' })
export class PhotoShrinker {
  /**
   * Gives the reduced photo, or rejects with a `PhotoRefusal`. A banner must also be wider than it is high, and wide
   * enough for a large screen.
   */
  async shrink(file: File, { banner = false } = {}): Promise<Blob> {
    if (!ACCEPTED_TYPES.includes(file.type)) {
      throw new PhotoRefusal('wrong-type');
    }
    if (file.size > HEAVIEST_FILE) {
      throw new PhotoRefusal('too-heavy');
    }
    const canvas = await this.draw(file, banner);
    for (const quality of [0.85, 0.7]) {
      const photo = await new Promise<Blob | null>((resolve) =>
        canvas.toBlob(resolve, 'image/jpeg', quality),
      );
      if (photo && photo.size <= HEAVIEST_RESULT) {
        return photo;
      }
    }
    throw new PhotoRefusal('unreadable');
  }

  private async draw(file: File, banner: boolean): Promise<HTMLCanvasElement> {
    let image: ImageBitmap;
    try {
      image = await createImageBitmap(file, { imageOrientation: 'from-image' });
    } catch {
      throw new PhotoRefusal('unreadable');
    }
    if (banner && (image.width <= image.height || image.width < NARROWEST_BANNER)) {
      const reason = image.width <= image.height ? 'not-landscape' : 'too-small';
      image.close();
      throw new PhotoRefusal(reason);
    }
    const scale = Math.min(1, LARGEST_SIDE / Math.max(image.width, image.height));
    const canvas = document.createElement('canvas');
    canvas.width = Math.max(1, Math.round(image.width * scale));
    canvas.height = Math.max(1, Math.round(image.height * scale));
    const brush = canvas.getContext('2d');
    if (!brush) {
      image.close();
      throw new PhotoRefusal('unreadable');
    }
    brush.fillStyle = 'white';
    brush.fillRect(0, 0, canvas.width, canvas.height);
    brush.drawImage(image, 0, 0, canvas.width, canvas.height);
    image.close();
    return canvas;
  }
}
