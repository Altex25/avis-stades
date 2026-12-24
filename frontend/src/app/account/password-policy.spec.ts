import { isStrongPassword, isTooLongPassword } from './password-policy';

describe('isStrongPassword', () => {
  it.each(['Tribune-Nord7', 'Supporters2026Lens', 'Tribune-Nord7' + 'é'.repeat(29) + 'a'])(
    'accepts %s',
    (password) => expect(isStrongPassword(password)).toBe(true),
  );

  it.each([
    '',
    'Court-1a',
    'Tribune-Nord',
    'tribune-nord7',
    'TRIBUNE-NORD7',
    'Supporters202',
    'supportersdulosc202',
    'allez les sang et or ce soir',
    'a'.repeat(24),
    'ABCDEFGHIJK1-ª',
    'Tribune-Nord7' + 'é'.repeat(30),
  ])('refuses %s', (password) => expect(isStrongPassword(password)).toBe(false));
});

describe('isTooLongPassword', () => {
  it('counts UTF-8 bytes like bcrypt', () => {
    expect(isTooLongPassword('é'.repeat(36))).toBe(false);
    expect(isTooLongPassword('é'.repeat(36) + 'a')).toBe(true);
  });
});
