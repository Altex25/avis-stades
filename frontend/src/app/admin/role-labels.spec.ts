import { formatDate, roleLabel, roleLabelInSentence } from './role-labels';

describe('role labels', () => {
  it('names each role', () => {
    expect(roleLabel('MEMBER')).toBe('Membre');
    expect(roleLabel('MODERATOR')).toBe('Modérateur');
    expect(roleLabel('ADMIN')).toBe('Administrateur');
  });

  it('names each role inside a sentence', () => {
    expect(roleLabelInSentence('MEMBER')).toBe('membre');
    expect(roleLabelInSentence('MODERATOR')).toBe('modérateur');
    expect(roleLabelInSentence('ADMIN')).toBe('administrateur');
  });

  it('formats dates in Paris time', () => {
    expect(formatDate('2026-12-08T13:02:00Z')).toBe('8 déc. 2026');
    expect(formatDate('2026-12-31T23:30:00Z')).toBe('1 janv. 2027');
  });
});
