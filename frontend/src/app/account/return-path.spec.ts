import { returnPath } from './return-path';

describe('returnPath', () => {
  it('keeps an address of the application', () => {
    expect(returnPath('/stades/san-siro/avis?etape=visite')).toBe(
      '/stades/san-siro/avis?etape=visite',
    );
    expect(returnPath('/')).toBe('/');
  });

  it.each([
    '//mechant.example',
    '/\\mechant.example',
    'https://mechant.example',
    'javascript:alert(1)',
    'stades/san-siro',
    '',
    '/\t/mechant.example',
    '/connexion',
    '/connexion?retour=%2F',
    null,
    undefined,
  ])('refuses a return address outside the application: %j', (address) => {
    expect(returnPath(address)).toBe('/');
  });
});
