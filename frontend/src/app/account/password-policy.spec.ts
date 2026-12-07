import { isStrongPassword, isTooLongPassword } from './password-policy';

describe('isStrongPassword', () => {
  it.each(['Tribune-Nord7', 'Supporters2026Lens', 'allez les sang et or ce soir'])(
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
    'a'.repeat(24),
    'ab'.repeat(12),
    'Une très longue phrase de passe accentuée, écrite à l’été près du stade Félix-Bollaert',
  ])('refuses %s', (password) => expect(isStrongPassword(password)).toBe(false));
});

describe('isTooLongPassword', () => {
  it('counts UTF-8 bytes like bcrypt', () => {
    expect(isTooLongPassword('é'.repeat(36))).toBe(false);
    expect(isTooLongPassword('é'.repeat(36) + 'a')).toBe(true);
  });
});
