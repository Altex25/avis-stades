import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ReviewPhoto } from './review-api';
import { ReviewPhotos } from './review-photos';

describe('ReviewPhotos', () => {
  let fixture: ComponentFixture<ReviewPhotos>;
  let page: HTMLElement;

  const photo = (id: string, description: string | null): ReviewPhoto => ({
    id,
    description,
    width: 1600,
    height: 1200,
    thumbnail: `https://storage/${id}/small.webp?signature`,
  });

  beforeAll(() => {
    HTMLDialogElement.prototype.showModal = function () {
      this.setAttribute('open', '');
    };
    HTMLDialogElement.prototype.close = function () {
      this.removeAttribute('open');
      this.dispatchEvent(new Event('close'));
    };
  });

  async function show(photos: ReviewPhoto[]) {
    fixture = TestBed.createComponent(ReviewPhotos);
    fixture.componentRef.setInput('photos', photos);
    fixture.componentRef.setInput('fullPath', 'api/stadiums/s1/reviews/r1/photos');
    page = fixture.nativeElement;
    document.body.append(page);
    await fixture.whenStable();
  }

  afterEach(() => page.remove());

  const text = (element: Element | null) => element?.textContent?.replace(/\s+/g, ' ').trim();
  const buttons = () => Array.from(page.querySelectorAll<HTMLButtonElement>('li button'));
  const dialog = () => page.querySelector('dialog')!;

  it('shows nothing without photo', async () => {
    await show([]);

    expect(page.querySelector('ul')).toBeNull();
  });

  it('names each thumbnail', async () => {
    await show([
      photo('p1', 'La tribune'),
      photo('p2', null),
      { ...photo('p3', 'Le parvis'), thumbnail: null },
    ]);

    expect(buttons().map((button) => button.getAttribute('aria-label') ?? text(button))).toEqual([
      'Agrandir la photo 1 : La tribune',
      'Agrandir la photo 2',
      'Agrandir la photo 3 : Le parvis',
    ]);
    const image = buttons()[0].querySelector('img')!;
    expect(image.getAttribute('src')).toBe('https://storage/p1/small.webp?signature');
    expect(image.alt).toBe('');
    expect(image.getAttribute('loading')).toBe('lazy');
    expect(buttons()[2].querySelector('img')).toBeNull();
  });

  it('loads a whole photo only when it is opened', async () => {
    await show([photo('p1', 'La tribune'), photo('p2', null)]);
    expect(dialog().querySelector('img')).toBeNull();

    buttons()[0].click();
    await fixture.whenStable();

    expect(dialog().hasAttribute('open')).toBe(true);
    const image = dialog().querySelector('img')!;
    expect(image.getAttribute('src')).toBe('api/stadiums/s1/reviews/r1/photos/p1');
    expect(image.alt).toBe('La tribune');
    expect(image.width).toBe(1600);
    expect(text(dialog().querySelector('h2'))).toBe('Photo 1 sur 2');
    expect(text(dialog())).toContain('La tribune');
    Array.from(dialog().querySelectorAll('button'))
      .find((button) => text(button) === 'Fermer')!
      .click();
    await fixture.whenStable();
    expect(dialog().hasAttribute('open')).toBe(false);
    expect(dialog().querySelector('img')).toBeNull();
  });

  it('names its window apart from those of the other reviews', async () => {
    await show([photo('p1', null)]);
    const other = TestBed.createComponent(ReviewPhotos);
    other.componentRef.setInput('photos', [photo('p2', null)]);
    other.componentRef.setInput('fullPath', 'api');
    await other.whenStable();

    const title = dialog().getAttribute('aria-labelledby')!;
    expect(dialog().querySelector('h2')!.id).toBe(title);
    expect(other.nativeElement.querySelector('h2').id).not.toBe(title);
  });

  it('shows the descriptions when the thumbnails cannot be read', async () => {
    await show([
      photo('p1', 'La tribune'),
      photo('p2', null),
      { ...photo('p3', 'Le parvis'), thumbnail: null },
    ]);
    buttons().forEach((button) => button.querySelector('img')?.dispatchEvent(new Event('error')));
    await fixture.whenStable();

    expect(buttons().map(text)).toEqual(['La tribune', 'Photo 2', 'Le parvis']);
  });

  it('explains that a photo cannot be loaded', async () => {
    await show([photo('p1', 'La tribune')]);
    buttons()[0].click();
    await fixture.whenStable();
    dialog().querySelector('img')!.dispatchEvent(new Event('error'));
    await fixture.whenStable();

    expect(text(dialog().querySelector('[role=alert]'))).toBe("La photo n'a pas pu être chargée.");
    const description = Array.from(dialog().querySelectorAll('p')).at(-1)!;
    expect(text(description)).toBe('La tribune');
    expect(description.hasAttribute('aria-hidden')).toBe(false);
  });
});
