import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Component } from '@angular/core';
import { PhotoRefusal, PhotoShrinker } from '../photos/photo-shrinker';
import { leaveGuard } from '../shell/leave-guard';
import { AdminStadium } from './admin-api';
import { StadiumEditor } from './stadium-editor';

@Component({ template: '' })
class Elsewhere {}

describe('StadiumEditor', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;
  let page: HTMLElement;
  const shrink = vi.fn();

  const address = 'api/admin/stadiums/san-siro';
  const bare: AdminStadium = {
    slug: 'san-siro',
    name: 'San Siro',
    city: 'Milan',
    country: 'Italie',
    photo: null,
    lastChange: null,
  };
  const illustrated: AdminStadium = {
    ...bare,
    photo: {
      small: 'https://photos.test/small.webp',
      large: 'https://photos.test/large.webp',
      framing: 'BOTTOM',
      author: 'Marie Dupont',
      licence: 'CC_BY_4_0',
      source: 'https://example.org/milan',
    },
    lastChange: {
      action: 'ADDED',
      changedAt: '2026-12-26T23:30:00Z',
      authorPseudo: 'karim_admin',
    },
  };

  beforeEach(async () => {
    HTMLDialogElement.prototype.showModal = function () {
      this.setAttribute('open', '');
    };
    HTMLDialogElement.prototype.close = function (value?: string) {
      this.removeAttribute('open');
      this.returnValue = value ?? '';
      this.dispatchEvent(new Event('close'));
    };
    vi.stubGlobal(
      'URL',
      Object.assign(URL, { createObjectURL: () => 'blob:new', revokeObjectURL: vi.fn() }),
    );
    shrink.mockReset();
    shrink.mockResolvedValue(new Blob(['photo'], { type: 'image/jpeg' }));
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(
          [
            {
              path: 'administration/stades/:slug',
              component: StadiumEditor,
              canDeactivate: [leaveGuard],
            },
            { path: '**', component: Elsewhere },
          ],
          withComponentInputBinding(),
        ),
        {
          provide: PhotoShrinker,
          useValue: { shrink: (file: File, options: unknown) => shrink(file, options) },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create();
    page = harness.fixture.nativeElement;
    document.body.append(page);
  });

  afterEach(() => {
    page.remove();
    vi.unstubAllGlobals();
    http.verify();
  });

  const text = (element: Element | null | undefined) =>
    element?.textContent?.replace(/\s+/g, ' ').trim();
  const byId = <T extends HTMLElement>(id: string) => page.querySelector<T>(`#${id}`)!;
  const button = (label: string) =>
    Array.from(page.querySelectorAll('form button')).find(
      (candidate): candidate is HTMLButtonElement => text(candidate) === label,
    )!;
  const stable = async () => {
    await new Promise((resolve) => setTimeout(resolve));
    await harness.fixture.whenStable();
  };
  const previews = () =>
    Array.from(page.querySelectorAll('app-banner-preview img')) as HTMLImageElement[];

  async function open(stadium: AdminStadium) {
    await harness.navigateByUrl('/administration/stades/san-siro');
    http.expectOne(address).flush(stadium);
    await stable();
  }

  async function choosePhoto() {
    const picker = page.querySelector<HTMLInputElement>('input[type=file]')!;
    Object.defineProperty(picker, 'files', {
      value: [new File(['x'], 'milan.jpg', { type: 'image/jpeg' })],
      configurable: true,
    });
    picker.dispatchEvent(new Event('change'));
    await stable();
  }

  async function fill(id: string, value: string) {
    const field = byId<HTMLInputElement | HTMLSelectElement>(id);
    field.value = value;
    field.dispatchEvent(new Event(field instanceof HTMLSelectElement ? 'change' : 'input'));
    await stable();
  }

  async function save() {
    page.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    await stable();
  }

  const saving = () => http.expectOne({ method: 'PUT', url: `${address}/photo` });
  const credit = async (body: FormData) => JSON.parse(await (body.get('credit') as Blob).text());

  it('shows a stadium without a photo', async () => {
    await open(bare);

    expect(text(page.querySelector('h2'))).toBe('San Siro');
    expect(page.textContent).toContain("Ce stade n'a pas encore de photo.");
    expect(button('Choisir une photo')).toBeTruthy();
    expect(button('Retirer la photo')).toBeUndefined();
    expect(previews()).toEqual([]);
    const links = Array.from(page.querySelectorAll('a')).map((link) => [
      text(link),
      link.getAttribute('href'),
    ]);
    expect(links).toContainEqual(['← Tous les stades', '/administration/stades']);
    expect(links).toContainEqual(['Voir la fiche', '/stades/san-siro']);
  });

  it('says who changed the photo last', async () => {
    await open(illustrated);
    expect(page.textContent).toContain('Ajoutée le 27 décembre 2026 par karim_admin.');
    expect(byId<HTMLInputElement>('photo-author').value).toBe('Marie Dupont');
    expect(byId<HTMLSelectElement>('photo-licence').value).toBe('CC_BY_4_0');
    expect(byId<HTMLInputElement>('photo-source').value).toBe('https://example.org/milan');
    expect(byId<HTMLInputElement>('photo-framing-BOTTOM').checked).toBe(true);
    expect(button('Changer de photo')).toBeTruthy();
  });

  it('keeps the change of a deleted account', async () => {
    await open({
      ...bare,
      lastChange: { action: 'REMOVED', changedAt: '2026-12-26T10:00:00Z', authorPseudo: null },
    });

    expect(page.textContent).toContain('Retirée le 26 décembre 2026 par un compte supprimé.');
  });

  it('previews the photo before saving', async () => {
    await open(bare);
    await choosePhoto();

    expect(shrink.mock.calls[0][1]).toEqual({ banner: true });
    expect(previews()).toHaveLength(2);
    expect(previews().every((image) => image.getAttribute('src') === 'blob:new')).toBe(true);
    expect(previews()[0].className).toContain('object-center');
    byId<HTMLInputElement>('photo-framing-TOP').click();
    await stable();
    expect(previews()[0].className).toContain('object-top');
    expect(Array.from(page.querySelectorAll('figcaption')).map(text)).toEqual([
      'Sur téléphone',
      'Sur ordinateur',
    ]);
    expect(page.querySelector('app-banner-preview [inert]')).not.toBeNull();
  });

  for (const [reason, message] of [
    ['wrong-type', "Ce format n'est pas accepté. Choisissez une photo JPEG, PNG ou WebP."],
    ['too-heavy', 'Cette photo dépasse 10 Mo.'],
    ['unreadable', "Ce fichier n'est pas une image lisible."],
    ['too-small', 'Cette photo est trop petite : il faut au moins 1 200 pixels de large.'],
    ['not-landscape', 'Cette photo est verticale ou carrée. Choisissez une photo horizontale.'],
  ] as const) {
    it(`refuses a photo with its reason: ${reason}`, async () => {
      shrink.mockRejectedValue(new PhotoRefusal(reason));
      await open(illustrated);
      await choosePhoto();

      expect(text(byId('photo-file-error'))).toBe(message);
      expect(byId('photo-file-error').getAttribute('role')).toBe('alert');
      expect(byId('choose-photo').getAttribute('aria-describedby')).toContain('photo-file-error');
      expect(previews()[0].getAttribute('src')).toBe('https://photos.test/large.webp');
    });
  }

  it('links each error to its field', async () => {
    await open(bare);
    await save();

    expect(text(document.activeElement)).toContain('Le formulaire contient des erreurs');
    expect(Array.from(page.querySelectorAll('app-error-summary a')).map(text)).toEqual([
      'Photo : Choisissez une photo.',
      "Auteur : Indiquez l'auteur de la photo.",
      'Licence : Choisissez une licence.',
    ]);
    for (const id of ['photo-author', 'photo-licence']) {
      expect(byId(id).getAttribute('aria-invalid')).toBe('true');
      expect(byId(id).getAttribute('aria-describedby')).toContain(`${id}-error`);
      expect(byId(`${id}-error`)).not.toBeNull();
    }
  });

  it('asks for the source only when needed', async () => {
    await open(illustrated);
    await fill('photo-source', '');
    await save();
    expect(text(byId('photo-source-error'))).toBe('Indiquez le lien vers la source de la photo.');

    await fill('photo-source', 'http://example.org');
    expect(text(byId('photo-source-error'))).toBe(
      'Saisissez une adresse complète, qui commence par https://',
    );

    await fill('photo-source', '');
    await fill('photo-licence', 'PERMISSION');
    expect(byId('photo-source-error')).toBeNull();
  });

  it('announces the saved photo', async () => {
    await open(bare);
    await choosePhoto();
    await fill('photo-author', '  Marie Dupont ');
    await fill('photo-licence', 'ASSOCIATION');
    await save();
    await save();

    const request = saving();
    const body = request.request.body as FormData;
    expect(body.has('photo')).toBe(true);
    expect(await credit(body)).toEqual({
      author: 'Marie Dupont',
      licence: 'ASSOCIATION',
      source: null,
      framing: 'MIDDLE',
    });
    request.flush(illustrated);
    await stable();

    expect(text(document.activeElement)).toBe('La photo est en ligne.');
    expect(previews()[0].getAttribute('src')).toBe('https://photos.test/large.webp');
  });

  it('saves the credit without sending the photo again', async () => {
    await open(illustrated);
    await fill('photo-author', 'Paul');
    await save();

    const request = saving();
    expect((request.request.body as FormData).has('photo')).toBe(false);
    request.flush({ ...illustrated, photo: { ...illustrated.photo!, author: 'Paul' } });
    await stable();

    expect(text(document.activeElement)).toBe('Les changements sont enregistrés.');
  });

  it('shows the errors found by the server', async () => {
    await open(illustrated);
    await choosePhoto();
    await save();
    saving().flush(
      { errors: [{ field: 'photo', code: 'invalid' }] },
      { status: 400, statusText: 'Bad Request' },
    );
    await stable();

    expect(text(byId('photo-file-error'))).toBe("Ce fichier n'est pas une image lisible.");
    expect(text(document.activeElement)).toContain('Le formulaire contient des erreurs');
  });

  for (const [status, message] of [
    [
      503,
      "La photo n'a pas pu être enregistrée. Votre saisie est conservée : réessayez dans quelques instants.",
    ],
    [
      403,
      'Votre session a expiré ou a perdu ses droits. Votre saisie est conservée : connectez-vous dans un nouvel onglet, puis réessayez.',
    ],
    [
      401,
      'Votre code est à confirmer de nouveau. Votre saisie est conservée : ouvrez « Administration » dans un nouvel onglet, saisissez le code, puis réessayez.',
    ],
  ] as const) {
    it(`keeps what was typed when the save is refused: ${status}`, async () => {
      await open(illustrated);
      await fill('photo-author', 'Paul');
      await save();
      saving().flush(null, { status, statusText: 'Refused' });
      await stable();

      expect(text(document.activeElement)).toBe(message);
      expect(byId<HTMLInputElement>('photo-author').value).toBe('Paul');
      await save();
      saving().flush(illustrated);
      await stable();
    });
  }

  it('blocks the entry while it is being saved', async () => {
    await open(illustrated);
    await fill('photo-author', 'Paul');
    await save();

    expect(byId('photo-author').closest('[inert]')).not.toBeNull();
    expect(byId('choose-photo').closest('[inert]')).not.toBeNull();
    expect(button('Enregistrer').closest('[inert]')).toBeNull();
    saving().flush(illustrated);
    await stable();
    expect(byId('photo-author').closest('[inert]')).toBeNull();
  });

  it('tells the rules before the first attempt', async () => {
    await open(bare);
    expect(text(byId('photo-file-hint'))).toMatch(/^Obligatoire\. Photo horizontale/);
    expect(text(byId('photo-source-hint'))).toContain('qui commence par https://');
  });

  it('does not ask for a photo that is being prepared', async () => {
    await open(bare);
    await save();
    expect(text(byId('photo-file-error'))).toBe('Choisissez une photo.');
    expect(byId('photo-file-error').hasAttribute('role')).toBe(false);
    let ready!: (photo: Blob) => void;
    shrink.mockReturnValue(new Promise<Blob>((resolve) => (ready = resolve)));

    await choosePhoto();
    expect(byId('photo-file-error')).toBeNull();

    ready(new Blob(['photo'], { type: 'image/jpeg' }));
    await stable();
    expect(byId('photo-file-error')).toBeNull();
    expect(previews()).toHaveLength(2);
  });

  it('asks before removing the photo', async () => {
    await open(illustrated);
    button('Retirer la photo').click();
    await stable();
    const dialog = page.querySelector<HTMLDialogElement>('dialog[open]')!;
    expect(text(dialog)).toContain('Retirer la photo de ce stade ?');
    dialog.close();
    await stable();
    http.expectNone({ method: 'DELETE' });

    button('Retirer la photo').click();
    await stable();
    page.querySelector<HTMLDialogElement>('dialog[open]')!.close('confirm');
    await stable();
    http.expectOne({ method: 'DELETE', url: `${address}/photo` }).flush(bare);
    await stable();

    expect(text(document.activeElement)).toBe('La photo est retirée.');
    expect(byId<HTMLInputElement>('photo-author').value).toBe('');
    expect(previews()).toEqual([]);
  });

  it('asks before leaving unsaved changes', async () => {
    await open(illustrated);
    await fill('photo-author', 'Paul');
    const leaving = TestBed.inject(Router).navigateByUrl('/ailleurs');
    await new Promise((resolve) => setTimeout(resolve, 20));
    const dialog = page.querySelector<HTMLDialogElement>('dialog[open]')!;
    expect(text(dialog)).toContain('Quitter sans enregistrer ?');
    dialog.close();

    expect(await leaving).toBe(false);
    expect(TestBed.inject(Router).url).toBe('/administration/stades/san-siro');
    expect(byId<HTMLInputElement>('photo-author').value).toBe('Paul');
  });

  it('leaves at once when nothing changed', async () => {
    await open(illustrated);
    await fill('photo-author', 'Paul');
    await fill('photo-author', 'Marie Dupont');

    expect(await TestBed.inject(Router).navigateByUrl('/ailleurs')).toBe(true);
  });

  it('explains an unknown stadium', async () => {
    await harness.navigateByUrl('/administration/stades/san-siro');
    http
      .expectOne(address)
      .flush({ code: 'stadium-not-found' }, { status: 404, statusText: 'Not Found' });
    await stable();

    expect(text(page.querySelector('[role=alert]'))).toBe("Ce stade n'est pas référencé.");
  });
});
