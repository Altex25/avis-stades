import { signal } from '@angular/core';

/** Reduced photo waiting to be sent, with an address that shows it in the page. */
export interface PhotoFile {
  /** Name of the chosen file, shown to its author only. */
  name: string;
  photo: Blob;
  preview: string;
}

/**
 * Reduced photos of a review being written, by identifier. They stay in memory until the form is left; one that is ready
 * after that is forgotten.
 */
export class PhotoFiles {
  private readonly files = signal<ReadonlyMap<string, PhotoFile>>(new Map());

  /** Whether photos are being reduced: the step must not be left meanwhile, as they would be missing. */
  readonly preparing = signal(false);
  /** What to announce about the photos. */
  readonly progress = signal('');
  closed = false;

  get(id: string): PhotoFile | undefined {
    return this.files().get(id);
  }

  add(id: string, name: string, photo: Blob): void {
    const preview = URL.createObjectURL(photo);
    this.files.update((files) => new Map(files).set(id, { name, photo, preview }));
  }

  remove(id: string): void {
    const file = this.get(id);
    if (file) {
      URL.revokeObjectURL(file.preview);
      this.files.update((files) => new Map([...files].filter(([other]) => other !== id)));
    }
  }

  /** Forgets everything, for good. */
  close(): void {
    this.closed = true;
    [...this.files().keys()].forEach((id) => this.remove(id));
  }
}
