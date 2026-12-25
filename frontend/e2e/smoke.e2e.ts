import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';

test.describe('single deployable', () => {
  test('serves the PWA, which reads the stadium catalogue from the API', async ({ page }) => {
    const catalogue = page.waitForResponse('**/api/stadiums');

    await page.goto('./');

    expect((await catalogue).status()).toBe(200);
    await expect(page).toHaveTitle('Trouver un stade · Avis Stades');
    await expect(page.locator('html')).toHaveAttribute('lang', 'fr');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Trouver un stade');
    await expect(page.getByRole('status')).toHaveText(/^\s*\d+ stades référencés\.\s*$/);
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

  test('finds a stadium with the keyboard only', async ({ page }) => {
    const axe = () =>
      new AxeBuilder({ page })
        .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
        .analyze();
    await page.goto('./');
    const field = page.getByRole('searchbox', { name: 'Stade, ville, pays ou club' });
    await field.focus();

    await page.keyboard.type('bollaert');
    await expect(page.getByRole('status')).toHaveText('1 stade trouvé pour « bollaert ».');
    await expect(field).toBeFocused();
    expect((await axe()).violations).toEqual([]);

    await page.keyboard.press('Tab');
    await expect(page.getByRole('link', { name: 'Stade Bollaert-Delelis' })).toBeFocused();
    await page.keyboard.press('Enter');
    const heading = page.getByRole('heading', { level: 1 });
    await expect(heading).toHaveText('Stade Bollaert-Delelis');
    await expect(heading).toBeFocused();
    await expect(page).toHaveTitle('Stade Bollaert-Delelis · Avis Stades');

    await page.goBack();
    await expect(field).toHaveValue('bollaert');
    await expect(page.getByRole('status')).toHaveText('1 stade trouvé pour « bollaert ».');
  });

  test('keeps the search field in view while typing at a high zoom level', async ({ page }) => {
    await page.setViewportSize({ width: 320, height: 256 });
    await page.goto('./');
    const field = page.getByRole('searchbox');
    await field.click();

    await page.keyboard.type('madrid');
    await expect(page.getByRole('status')).toHaveText(/\d+ stades trouvés pour « madrid »\./);
    await expect(field).toBeInViewport();
  });

  test('shows the ratings, costs and reviews of a stadium', { tag: '@demo' }, async ({ page }) => {
    const axe = () =>
      new AxeBuilder({ page })
        .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
        .analyze();
    const reviews = page.locator('[data-reviews] > li');

    await page.goto('stades/stade-bollaert-delelis');

    await expect(page.getByRole('heading', { name: 'Accessibilité PMR' })).toBeVisible();
    await expect(page.getByText('9 avis sur 12 la renseignent.')).toBeVisible();
    await expect(page.getByRole('row', { name: /^Total/ })).toBeVisible();
    await expect(reviews).toHaveCount(10);
    await expect(reviews.first()).toContainText('Avis de démonstration');
    const card = (await page.locator('app-stadium-figures > div').boundingBox())!;
    const lastLine = (await page.getByText(/^\s*Par supporter/).boundingBox())!;
    expect(card.y + card.height - lastLine.y - lastLine.height).toBeLessThan(40);
    expect((await axe()).violations).toEqual([]);

    await reviews.first().getByText('Détail des notes').press('Enter');
    await expect(reviews.first().getByText('Ambiance : 4 sur 5')).toBeVisible();
    await page.getByRole('button', { name: "Voir plus d'avis" }).press('Enter');
    await expect(reviews).toHaveCount(12);
    const firstNew = reviews.nth(10).getByRole('heading');
    await expect(firstNew).toBeFocused();
    await expect(firstNew).toHaveCSS('outline-style', 'solid');
    await expect(page.getByRole('button', { name: "Voir plus d'avis" })).toHaveCount(0);
    await expect(page.getByText('Avis de démonstration masqué.')).toHaveCount(0);
    expect((await axe()).violations).toEqual([]);
  });

  test('says accessibly that a stadium has no review', { tag: '@demo' }, async ({ page }) => {
    await page.goto('stades/san-siro');

    await expect(page.getByRole('heading', { level: 1 })).toHaveText('San Siro');
    await expect(page.getByText("Pas encore d'avis sur ce stade.")).toBeVisible();

    const results = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
      .analyze();
    expect(results.violations).toEqual([]);
  });

  test('keeps a long comment within a narrow screen', { tag: '@demo' }, async ({ page }) => {
    await page.route('**/api/stadiums/*/reviews?page=0', (route) =>
      route.fulfill({
        json: {
          reviews: [
            {
              id: 'r1',
              author: 'W'.repeat(30),
              visitedOn: '2026-11-09',
              publishedAt: '2026-11-12T10:00:00Z',
              rating: 4.3,
              ratings: [{ criterion: 'VALUE_FOR_MONEY', value: 4 }],
              totalCost: 1082.5,
              comment: `Début\n${'a'.repeat(1990)}`,
              demo: true,
            },
          ],
          hasMore: false,
        },
      }),
    );
    await page.setViewportSize({ width: 320, height: 640 });

    await page.goto('stades/stade-bollaert-delelis');

    await expect(page.getByText(/^Début/)).toHaveCSS('white-space-collapse', 'preserve-breaks');
    await expect(page.getByRole('row', { name: /^Total/ })).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(
      320,
    );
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
    ['stades/inconnu', 'Stade introuvable'],
    ['moderation', 'Espace modération'],
    ['administration', 'Administration'],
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

  test.describe('with the API simulated', () => {
    test.use({ serviceWorkers: 'block' });

    test.beforeEach(async ({ page }) => {
      await page.route('**/api/session', (route) =>
        route.fulfill({ json: { pseudo: 'Sophie', role: 'MODERATOR', secondFactor: false } }),
      );
      await page.route('**/api/moderation/workspace', (route) =>
        route.fulfill({
          status: 401,
          contentType: 'application/problem+json',
          body: JSON.stringify({ status: 401, code: 'second-factor-required' }),
        }),
      );
      await page.route('**/api/session/code', (route) =>
        route.fulfill({
          status: 202,
          json: {
            maskedEmail: 's•••@example.org',
            expiresAt: new Date(Date.now() + 300_000).toISOString(),
          },
        }),
      );
    });

    test('moves the focus to the code screen heading when opened from the header', async ({
      page,
    }) => {
      await page.goto('./');
      await page.getByRole('link', { name: 'Modération' }).click();

      const heading = page.getByRole('heading', { level: 1 });
      await expect(heading).toHaveText('Confirmez votre connexion');
      await expect(heading).toBeFocused();
    });

    test('asks a moderator for the one-time code accessibly', async ({ page }) => {
      const axe = () =>
        new AxeBuilder({ page })
          .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
          .analyze();

      await page.goto('moderation');
      await expect(page.getByRole('heading', { level: 1 })).toHaveText('Confirmez votre connexion');
      expect((await axe()).violations).toEqual([]);

      await page.getByRole('button', { name: "M'envoyer un code" }).click();
      const field = page.getByLabel('Code reçu par e-mail');
      await expect(field).toBeFocused();
      await expect(page.getByText('à 6 chiffres à s•••@example.org')).toBeVisible();
      expect((await axe()).violations).toEqual([]);

      await page.getByRole('button', { name: 'Valider' }).click();
      const error = page.getByRole('region', { name: 'Saisissez les 6 chiffres du code.' });
      await expect(error).toBeFocused();
      await expect(field).toHaveAttribute('aria-invalid', 'true');
      expect((await axe()).violations).toEqual([]);
    });
  });

  test.describe('administration with the API simulated', () => {
    test.use({ serviceWorkers: 'block' });

    const julien = {
      id: 'j1',
      pseudo: 'julien_v',
      maskedEmail: 'j•••@orange.fr',
      role: 'MEMBER',
      registeredAt: '2026-10-03T10:00:00Z',
      roleChangedAt: null,
    };
    const karim = {
      id: 'k1',
      pseudo: 'karim_admin',
      maskedEmail: 'k•••@example.org',
      role: 'ADMIN',
      registeredAt: '2026-09-01T10:00:00Z',
      roleChangedAt: null,
    };

    const axe = (page: import('@playwright/test').Page) =>
      new AxeBuilder({ page })
        .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
        .analyze();

    test.beforeEach(async ({ page }) => {
      await page.route('**/api/session', (route) =>
        route.fulfill({ json: { pseudo: 'karim_admin', role: 'ADMIN', secondFactor: true } }),
      );
      await page.route('**/api/admin/team', (route) => route.fulfill({ json: [karim] }));
      await page.route('**/api/admin/role-changes', (route) =>
        route.fulfill({
          json: [
            {
              changedAt: '2026-12-08T13:02:00Z',
              authorPseudo: 'karim_admin',
              accountPseudo: 'modo_claire',
              previousRole: 'MEMBER',
              newRole: 'MODERATOR',
            },
          ],
        }),
      );
      await page.route(
        (url) => url.pathname.endsWith('/api/admin/accounts'),
        (route) => route.fulfill({ json: [julien] }),
      );
      await page.route('**/api/admin/accounts/j1', (route) => route.fulfill({ json: julien }));
      await page.route('**/api/admin/accounts/k1', (route) => route.fulfill({ json: karim }));
    });

    test('finds an account and gives it a role accessibly', async ({ page }) => {
      await page.route('**/api/admin/accounts/j1/role', (route) =>
        route.fulfill({ json: { ...julien, role: 'MODERATOR' } }),
      );

      await page.goto('administration');
      await expect(
        page.getByRole('heading', { level: 2, name: 'Équipe', exact: true }),
      ).toBeVisible();
      expect((await axe(page)).violations).toEqual([]);

      await page.getByLabel('Pseudo ou adresse e-mail exacte').fill('julien');
      await page.getByRole('button', { name: 'Rechercher' }).click();
      await expect(page.getByRole('status').filter({ hasText: '1 compte trouvé' })).toBeVisible();
      expect((await axe(page)).violations).toEqual([]);

      await page.getByRole('link', { name: 'Voir la fiche de julien_v' }).click();
      await expect(page.getByRole('heading', { level: 2, name: 'julien_v' })).toBeVisible();
      expect((await axe(page)).violations).toEqual([]);

      await page.getByRole('radio', { name: /Modérateur/ }).check();
      await page.getByRole('button', { name: 'Enregistrer le rôle' }).click();
      const confirmation = page.getByText('julien_v a maintenant le rôle modérateur.');
      await expect(confirmation).toBeFocused();
      expect((await axe(page)).violations).toEqual([]);
    });

    test('explains why the last administrator keeps the role', async ({ page }) => {
      await page.route('**/api/admin/accounts/k1/role', (route) =>
        route.fulfill({
          status: 409,
          contentType: 'application/problem+json',
          body: JSON.stringify({ status: 409, code: 'last-admin' }),
        }),
      );

      await page.goto('administration/comptes/k1');
      await page.getByRole('radio', { name: /Membre/ }).check();
      await page.getByRole('button', { name: 'Enregistrer le rôle' }).click();

      const refusal = page.getByRole('alert');
      await expect(refusal).toHaveText(/karim_admin est le dernier administrateur\./);
      await expect(refusal).toBeFocused();
      expect((await axe(page)).violations).toEqual([]);
    });
  });

  test.describe('account deletion with the API simulated', () => {
    test.use({ serviceWorkers: 'block' });

    const axe = (page: import('@playwright/test').Page) =>
      new AxeBuilder({ page })
        .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
        .analyze();

    test('deletes the account accessibly', async ({ page }) => {
      await page.route('**/api/session', (route) =>
        route.fulfill({ json: { pseudo: 'ogcn_06', role: 'MEMBER', secondFactor: false } }),
      );
      await page.route('**/api/account', (route) =>
        route.fulfill({
          json: {
            pseudo: 'ogcn_06',
            email: 'marc@example.org',
            role: 'MEMBER',
            registeredAt: '2026-10-03T10:00:00Z',
          },
        }),
      );
      let attempts = 0;
      await page.route('**/api/account/deletion', (route) =>
        ++attempts === 1
          ? route.fulfill({
              status: 400,
              contentType: 'application/problem+json',
              body: JSON.stringify({ status: 400, code: 'wrong-password' }),
            })
          : route.fulfill({ status: 204 }),
      );

      await page.goto('./');
      await page.getByRole('link', { name: /^ogcn_06 ?, mon compte$/ }).click();
      await expect(page.getByRole('heading', { level: 2, name: 'Profil' })).toBeVisible();
      expect((await axe(page)).violations).toEqual([]);

      await page.getByRole('link', { name: 'Supprimer mon compte…' }).click();
      await expect(
        page.getByRole('heading', { level: 1, name: 'Supprimer mon compte' }),
      ).toBeVisible();
      await page.getByLabel('Mot de passe actuel').fill('Tribune-Sud8');
      await page.getByRole('button', { name: 'Supprimer définitivement' }).click();
      const refusal = page.getByRole('alert');
      await expect(refusal).toHaveText('Mot de passe incorrect.');
      await expect(refusal).toBeFocused();
      expect((await axe(page)).violations).toEqual([]);

      await page.getByLabel('Mot de passe actuel').fill('Tribune-Nord7');
      await page.getByRole('button', { name: 'Supprimer définitivement' }).click();
      const confirmation = page.getByText(
        'Votre compte a été supprimé. Un e-mail de confirmation vous a été envoyé.',
      );
      await expect(confirmation).toBeFocused();
      await expect(page).toHaveURL(/\/$/);
      await expect(page.getByRole('link', { name: 'Se connecter' })).toBeVisible();
      expect((await axe(page)).violations).toEqual([]);
    });
  });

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
