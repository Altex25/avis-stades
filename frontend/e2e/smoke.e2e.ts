import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';

test.describe('single deployable', () => {
  test('serves the PWA, which reads the stadium catalogue from the API', async ({ page }) => {
    const catalogue = page.waitForResponse('**/api/stadiums');

    await page.goto('./');

    expect((await catalogue).status()).toBe(200);
    await expect(page).toHaveTitle('Accueil · Avis Stades');
    await expect(page.locator('html')).toHaveAttribute('lang', 'fr');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Avis Stades');
    await expect(page.getByRole('status')).toContainText(/référencés?\./);
  });

  test('offers a skip link as the first keyboard stop', async ({ page }) => {
    await page.goto('./');

    await page.keyboard.press('Tab');
    const skipLink = page.getByRole('link', { name: 'Aller au contenu' });
    await expect(skipLink).toBeFocused();
    await skipLink.press('Enter');
    await expect(page.getByRole('main')).toBeFocused();
    await expect(page).toHaveURL(/\/avis-stades\/$/);
  });

  test('has no WCAG A or AA violation detected by axe', async ({ page }) => {
    await page.goto('./');
    await expect(page.getByRole('status')).toContainText(/référencé/);

    const results = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
      .analyze();

    expect(results.violations).toEqual([]);
  });

  test('validates the registration form accessibly without sending it', async ({ page }) => {
    await page.goto('inscription');
    await expect(page).toHaveTitle('Créer un compte · Avis Stades');

    await page.getByRole('button', { name: 'Créer mon compte' }).click();

    const summary = page.getByRole('region', { name: 'Le formulaire contient des erreurs' });
    await expect(summary).toBeFocused();
    await expect(summary.getByRole('listitem')).toHaveCount(4);
    await expect(page.getByLabel('Pseudo')).toHaveAttribute('aria-invalid', 'true');
    const results = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
      .analyze();
    expect(results.violations).toEqual([]);
  });

  for (const [path, heading] of [
    ['connexion', 'Se connecter'],
    ['verification?jeton=exemple', "Confirmation de l'adresse e-mail"],
    ['nouveau-lien', 'Recevoir un nouveau lien de confirmation'],
    ['conditions-utilisation', "Conditions d'utilisation"],
    ['page-inconnue', 'Page introuvable'],
  ]) {
    test(`shows ${path} without WCAG A or AA violation`, async ({ page }) => {
      await page.goto(path);
      await expect(page.getByRole('heading', { level: 1 })).toHaveText(heading);

      const results = await new AxeBuilder({ page })
        .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
        .analyze();
      expect(results.violations).toEqual([]);
    });
  }

  test('sends HSTS and secure cookies when served over TLS', async ({ request, baseURL }) => {
    test.skip(!baseURL!.startsWith('https:'), 'TLS ends at the recette proxy');

    const response = await request.get('./');

    expect(response.headers()['strict-transport-security']).toBe(
      'max-age=31536000 ; includeSubDomains',
    );
    const csrfCookie = response
      .headersArray()
      .find(
        ({ name, value }) => name.toLowerCase() === 'set-cookie' && value.startsWith('XSRF-TOKEN='),
      );
    expect(csrfCookie?.value).toMatch(/;\s*Secure/i);
  });

  test('exposes only the health probe of Actuator', async ({ request }) => {
    const health = await request.get('actuator/health');
    expect(health.status()).toBe(200);
    expect(await health.json()).toMatchObject({ status: 'UP' });

    expect((await request.get('actuator/env')).status()).toBe(403);
  });
});
