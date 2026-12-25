describe('review labels', () => {
  afterEach(() => vi.unstubAllEnvs());

  it('keeps the visit date in any time zone', async () => {
    vi.stubEnv('TZ', 'America/Los_Angeles');
    expect(new Date('2026-11-09').getDate()).toBe(8);

    vi.resetModules();
    const { dayText, instantText } = await import('./review-labels');

    expect(dayText('2026-11-09')).toBe('9 novembre 2026');
    expect(instantText('2026-11-12T23:30:00Z')).toBe('13 novembre 2026');
  });
});
