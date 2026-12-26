import { outcomeText, reasonsText, sinceText } from './moderation-labels';

describe('moderation labels', () => {
  it.each([
    ['2026-12-26T22:30:00Z', "aujourd'hui"],
    ['2026-12-26T00:30:00Z', "aujourd'hui"],
    ['2026-12-25T22:59:00Z', 'hier'],
    ['2026-12-25T23:30:00Z', "aujourd'hui"],
    ['2026-12-24T12:00:00Z', 'il y a 2 jours'],
    ['2026-11-26T12:00:00Z', 'il y a 30 jours'],
  ])('counts the days in Paris since %s', (instant, text) => {
    expect(sinceText(instant, new Date('2026-12-26T22:45:00Z'))).toBe(text);
  });

  it('names a decision', () => {
    expect(outcomeText({ outcome: 'KEPT', ground: null })).toBe('Gardé');
    expect(outcomeText({ outcome: 'HIDDEN', ground: 'OFFENSIVE' })).toBe(
      'Masqué · propos injurieux',
    );
    expect(outcomeText({ outcome: 'RESTORED', ground: null })).toBe('Rétabli');
    expect(outcomeText({ outcome: 'DELETED', ground: 'FAKE' })).toBe('Supprimé · faux avis');
  });

  it('counts the reasons', () => {
    expect(
      reasonsText([
        { reason: 'OFFENSIVE', count: 3 },
        { reason: 'OFF_TOPIC', count: 1 },
      ]),
    ).toBe('Propos injurieux × 3, Hors sujet × 1');
  });
});
