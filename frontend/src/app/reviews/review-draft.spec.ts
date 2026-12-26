import {
  emptyDraft,
  overallRating,
  parseAmount,
  todayInParis,
  toSubmission,
  totalCost,
} from './review-draft';

describe('review draft', () => {
  afterEach(() => {
    vi.unstubAllEnvs();
    vi.useRealTimers();
  });

  it.each([
    ['12,50', 12.5],
    ['12.5', 12.5],
    ['1 200,50', 1200.5],
    ['1\u202f200,50', 1200.5],
    ['1\u00a0200', 1200],
    ['12 €', 12],
    ['12€50', 12.5],
    ['12 € 50', 12.5],
    ['1 200,50 €', 1200.5],
    ['12 50', 'invalid'],
    ['1 20', 'invalid'],
    ['€12', 'invalid'],
    [' 0 ', 0],
    ['-5', -5],
    ['99999999999', 99999999999],
    ['', null],
    ['  ', null],
    ['12,505', 'invalid'],
    ['douze', 'invalid'],
    ['1,2,3', 'invalid'],
    ['€', 'invalid'],
    ['1e3', 'invalid'],
  ])('reads amounts as people type them: %j', (text, amount) => {
    expect(parseAmount(text)).toBe(amount);
  });

  it('adds up amounts to the cent', () => {
    const draft = emptyDraft();
    expect(totalCost(draft)).toBeNull();

    draft.costs.TRANSPORT = '0,1';
    draft.costs.FOOD = '0,2';
    expect(totalCost(draft)).toBe(0.3);

    draft.costs.TICKET = 'trente';
    draft.costs.OTHER = '-4';
    expect(totalCost(draft)).toBe(0.3);

    draft.costs = { ...emptyDraft().costs, TICKET: '0' };
    expect(totalCost(draft)).toBe(0);
  });

  it('averages the criteria that are rated', () => {
    const draft = emptyDraft();
    expect(overallRating(draft)).toBeNull();

    draft.ratings.ATMOSPHERE = '5';
    draft.ratings.ACCESS = '2';
    draft.ratings.REDUCED_MOBILITY = 'UNKNOWN';
    expect(overallRating(draft)).toBe(3.5);
  });

  it('uses the day in Paris', () => {
    vi.stubEnv('TZ', 'America/Los_Angeles');
    vi.useFakeTimers({ now: new Date('2026-12-24T23:30:00Z'), toFake: ['Date'] });

    expect(new Date().getDate()).toBe(24);
    expect(todayInParis()).toBe('2026-12-25');
  });

  it('leaves out what the author does not know', () => {
    const draft = emptyDraft();
    draft.visitedOn = '2026-11-09';
    draft.costs.TICKET = '30';
    draft.departureCity = '  ';
    for (const criterion of [
      'ATMOSPHERE',
      'CATERING',
      'ACCESS',
      'COMFORT',
      'VALUE_FOR_MONEY',
    ] as const) {
      draft.ratings[criterion] = '4';
    }
    draft.ratings.REDUCED_MOBILITY = 'UNKNOWN';

    expect(toSubmission('r1', draft)).toEqual({
      id: 'r1',
      visitedOn: '2026-11-09',
      ratings: { ATMOSPHERE: 4, CATERING: 4, ACCESS: 4, COMFORT: 4, VALUE_FOR_MONEY: 4 },
      costs: { TICKET: 30 },
    });
  });

  it('sends everything the author gives', () => {
    const draft = emptyDraft();
    draft.visitedOn = '2026-11-09';
    draft.costs.TRANSPORT = '1 200,50';
    draft.ratings.REDUCED_MOBILITY = '2';
    draft.transport = 'TRAIN';
    draft.departureCity = ' Lille ';
    draft.comment = ' Belle ambiance. ';

    expect(toSubmission('r1', draft)).toMatchObject({
      ratings: { REDUCED_MOBILITY: 2 },
      costs: { TRANSPORT: 1200.5 },
      transport: 'TRAIN',
      departureCity: 'Lille',
      comment: 'Belle ambiance.',
    });
  });
});
