import { TestBed } from '@angular/core/testing';
import { PhotoCredit } from './photo-credit';
import { StadiumPhoto } from './stadium-api';

describe('PhotoCredit', () => {
  async function show(photo: Pick<StadiumPhoto, 'author' | 'licence' | 'source'>) {
    const fixture = TestBed.createComponent(PhotoCredit);
    fixture.componentRef.setInput('photo', photo);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    return {
      text: element.textContent!.replace(/\s+/g, ' ').trim(),
      links: Array.from(element.querySelectorAll('a')).map((link) => [
        link.textContent!.trim(),
        link.getAttribute('href'),
        link.getAttribute('rel'),
      ]),
    };
  }

  it('names the author of a photo of the association', async () => {
    for (const licence of ['ASSOCIATION', 'PERMISSION'] as const) {
      const credit = await show({ author: 'Marie Dupont', licence, source: null });

      expect(credit.text).toBe('Photo : Marie Dupont');
      expect(credit.links).toEqual([]);
    }
  });

  it('leads to the source of a photo in the public domain', async () => {
    const credit = await show({
      author: 'Marie Dupont',
      licence: 'PUBLIC_DOMAIN',
      source: 'https://example.org/lens',
    });

    expect(credit.text).toBe('Photo : Marie Dupont, domaine public');
    expect(credit.links).toEqual([['Marie Dupont', 'https://example.org/lens', 'noopener']]);
  });

  it('gives the licence of a Creative Commons photo and says that it is cropped', async () => {
    const source = 'https://example.org/lens';
    const expected = {
      CC0: ['CC0 1.0', 'publicdomain/zero/1.0'],
      CC_BY_2_0: ['CC BY 2.0', 'licenses/by/2.0'],
      CC_BY_3_0: ['CC BY 3.0', 'licenses/by/3.0'],
      CC_BY_4_0: ['CC BY 4.0', 'licenses/by/4.0'],
      CC_BY_SA_2_0: ['CC BY-SA 2.0', 'licenses/by-sa/2.0'],
      CC_BY_SA_3_0: ['CC BY-SA 3.0', 'licenses/by-sa/3.0'],
      CC_BY_SA_4_0: ['CC BY-SA 4.0', 'licenses/by-sa/4.0'],
    } as const;
    for (const [licence, [label, path]] of Object.entries(expected)) {
      const credit = await show({
        author: 'Marie',
        licence: licence as keyof typeof expected,
        source,
      });

      expect(credit.text).toBe(`Photo : Marie, ${label}, recadrée`);
      expect(credit.links).toEqual([
        ['Marie', source, 'noopener'],
        [label, `https://creativecommons.org/${path}/deed.fr`, 'noopener'],
      ]);
    }
  });
});
