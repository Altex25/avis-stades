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

  test('sends a visitor to sign in before writing a review', async ({ page }) => {
    await page.goto('stades/san-siro');
    await page.getByRole('link', { name: 'Donner mon avis' }).click();

    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Se connecter');
    expect(new URL(page.url()).searchParams.get('retour')).toBe('/stades/san-siro/avis');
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
              photos: [],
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

    const stadium = {
      slug: 'san-siro',
      name: 'San Siro',
      city: 'Milan',
      country: 'Italie',
      photo: null,
      lastChange: null,
    };

    /** White photo, the worst background for a white text. */
    const whitePhoto = async (
      page: import('@playwright/test').Page,
      width: number,
      height: number,
    ) =>
      Buffer.from(
        await page.evaluate(
          ([w, h]) => {
            const canvas = document.createElement('canvas');
            canvas.width = w;
            canvas.height = h;
            const brush = canvas.getContext('2d')!;
            brush.fillStyle = 'white';
            brush.fillRect(0, 0, w, h);
            return canvas.toDataURL('image/jpeg').split(',')[1];
          },
          [width, height],
        ),
        'base64',
      );

    test('adds a photo to a stadium with the keyboard only', async ({ page }) => {
      const item = { ...stadium, id: 's1', clubs: [], hasPhoto: false };
      await page.route(
        (url) => url.pathname.endsWith('/api/admin/stadiums'),
        (route) => route.fulfill({ json: { total: 99, withPhoto: 12, stadiums: [item] } }),
      );
      await page.route('**/api/admin/stadiums/san-siro', (route) =>
        route.fulfill({ json: stadium }),
      );
      await page.goto('administration');
      await page.getByRole('link', { name: 'Stades', exact: true }).press('Enter');
      await expect(page.getByText('12 stades sur 99 ont une photo.')).toBeVisible();
      await page.getByLabel('Stade, ville, pays ou club').fill('milan');
      await expect(page).toHaveURL(/q=milan/);
      expect((await axe(page)).violations).toEqual([]);
      await page.getByRole('link', { name: 'Modifier San Siro' }).press('Enter');
      await expect(page.getByRole('heading', { name: 'San Siro' })).toBeVisible();
      await page.getByRole('button', { name: 'Enregistrer' }).press('Enter');
      await expect(
        page.getByRole('region', { name: 'Le formulaire contient des erreurs' }),
      ).toBeFocused();
      expect((await axe(page)).violations).toEqual([]);

      const choose = async (width: number, height: number) => {
        const choosing = page.waitForEvent('filechooser');
        await page
          .getByRole('button', { name: /photo$/ })
          .first()
          .press('Enter');
        await (
          await choosing
        ).setFiles({
          name: 'stade.jpg',
          mimeType: 'image/jpeg',
          buffer: await whitePhoto(page, width, height),
        });
      };
      await choose(1199, 800);
      await expect(page.getByText('Cette photo est trop petite').first()).toBeVisible();
      await choose(1000, 1400);
      await expect(page.getByText('Cette photo est verticale').first()).toBeVisible();
      await choose(3000, 2000);
      await expect(page.getByText("Photo prête : vérifiez l'aperçu.")).toBeVisible();
      const reduced = await page
        .locator('app-banner-preview img')
        .first()
        .evaluate(async (image: HTMLImageElement) => {
          await image.decode();
          return image.naturalWidth;
        });
      expect(reduced).toBe(1600);
      await page.getByRole('radio', { name: 'Le haut' }).press('Space');
      await page.getByLabel(/^Auteur/).fill('Marie Dupont');
      await page.getByLabel(/^Licence/).selectOption({ label: 'CC BY-SA 4.0' });
      await page.getByLabel(/^Lien vers la source/).fill('https://example.org/milan');
      expect((await axe(page)).violations).toEqual([]);

      const sent = page.waitForRequest((request) => request.method() === 'PUT');
      await page.route('**/api/admin/stadiums/san-siro/photo', (route) =>
        route.fulfill({
          json: {
            ...stadium,
            lastChange: {
              action: 'ADDED',
              changedAt: '2026-12-26T10:00:00Z',
              authorPseudo: 'karim_admin',
            },
          },
        }),
      );
      await page.getByRole('button', { name: 'Enregistrer' }).press('Enter');
      expect((await sent).headers()['content-type']).toContain('multipart/form-data');
      await expect(page.getByText('La photo est en ligne.')).toBeFocused();
      await expect(page.getByText('Ajoutée le 26 décembre 2026 par karim_admin.')).toBeVisible();
    });

    test('keeps the banner of a stadium readable everywhere', async ({ page }) => {
      const body = await whitePhoto(page, 1600, 900);
      await page.route('**/photos.test/**', (route) =>
        route.fulfill({ body, contentType: 'image/jpeg' }),
      );
      await page.route('**/api/stadiums/san-siro', (route) =>
        route.fulfill({
          json: {
            ...stadium,
            id: '00000000-0000-4000-9000-000000000001',
            name: 'Stadionamenlos'.repeat(6),
            clubs: ['AC Milan', 'Inter Milan'],
            capacity: 75817,
            photo: {
              small: 'https://photos.test/small.webp',
              large: 'https://photos.test/large.webp',
              framing: 'MIDDLE',
              author: 'Mariedupont'.repeat(9),
              licence: 'CC_BY_SA_4_0',
              source: 'https://example.org/milan',
            },
          },
        }),
      );
      const banner = page.locator('app-stadium-banner');
      for (const [width, photo] of [
        [320, 'small'],
        [1280, 'large'],
      ] as const) {
        await page.setViewportSize({ width, height: 700 });
        await page.goto('stades/san-siro');
        const image = banner.locator('img');
        await expect
          .poll(() => image.evaluate((element: HTMLImageElement) => element.naturalWidth))
          .toBe(1600);
        expect(await image.evaluate((element: HTMLImageElement) => element.currentSrc)).toContain(
          photo,
        );
        const box = (await banner.locator('> div').boundingBox())!;
        const inside = await page.evaluate(() => document.documentElement.clientWidth);
        expect([Math.round(box.x), Math.round(box.width)]).toEqual([0, inside]);
        const header = (await page.locator('header').boundingBox())!;
        expect(Math.round(box.y)).toBe(Math.round(header.y + header.height));
        expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(inside);
        expect((await axe(page)).violations).toEqual([]);
      }
      const contrast = await banner
        .locator('.absolute')
        .last()
        .evaluate((veil) => {
          const canvas = document.createElement('canvas');
          canvas.width = canvas.height = 1;
          const brush = canvas.getContext('2d')!;
          brush.fillStyle = 'white';
          brush.fillRect(0, 0, 1, 1);
          brush.fillStyle = getComputedStyle(veil).backgroundColor;
          brush.fillRect(0, 0, 1, 1);
          const [red, green, blue] = Array.from(brush.getImageData(0, 0, 1, 1).data)
            .map((value) => value / 255)
            .map((value) => (value <= 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4));
          return 1.05 / (0.2126 * red + 0.7152 * green + 0.0722 * blue + 0.05);
        });
      expect(contrast).toBeGreaterThanOrEqual(4.5);

      const edit = page.getByRole('link', { name: 'Modifier la page du stade' });
      await expect(edit).toHaveAttribute('href', /administration\/stades\/san-siro$/);
      await page.getByRole('link', { name: 'Donner mon avis' }).focus();
      await page.keyboard.press('Tab');
      await expect(edit).toBeFocused();
      expect(await edit.evaluate((link) => getComputedStyle(link).outlineColor)).toMatch(
        /255, 255, 255|oklch\(1 |rgb\(255|#fff/,
      );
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

  test.describe('review submission with the session and the submission simulated', () => {
    test.use({ serviceWorkers: 'block' });

    const axe = (page: import('@playwright/test').Page) =>
      new AxeBuilder({ page })
        .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
        .analyze();
    const heading = (page: import('@playwright/test').Page) =>
      page.getByRole('heading', { level: 1 });

    test.beforeEach(async ({ page }) => {
      await page.route('**/api/session', (route) =>
        route.fulfill({ json: { pseudo: 'Marc62', role: 'MEMBER', secondFactor: false } }),
      );
    });

    async function expectAccessible(page: import('@playwright/test').Page) {
      expect((await axe(page)).violations).toEqual([]);
      const width = page.viewportSize()!.width;
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(
        width,
      );
    }

    test('submits a review with the keyboard only', async ({ page }) => {
      let sent: Record<string, unknown> = {};
      await page.route('**/api/stadiums/*/reviews', (route) => {
        if (route.request().method() !== 'POST') {
          return route.continue();
        }
        sent = route.request().postDataJSON();
        return route.fulfill({ status: 201, json: {} });
      });
      const go = () => page.getByRole('button', { name: 'Continuer' }).press('Enter');

      await page.goto('conditions-utilisation');
      await page.goto('stades/san-siro/avis');
      await expect(heading(page)).toHaveText('Quand y êtes-vous allé ?');
      await page.getByLabel('Date de la visite').fill('2026-11-09');
      await page.getByLabel(/Mode de transport/).selectOption({ label: 'Train' });
      await page.getByLabel(/Ville de départ/).pressSequentially('Lille');
      await expectAccessible(page);
      await page.keyboard.press('Enter');

      await expect(heading(page)).toHaveText('Combien avez-vous dépensé ?');
      await expect(heading(page)).toBeFocused();
      await expect(page).toHaveTitle('Étape 2 sur 5 : Coûts · Donner mon avis · Avis Stades');
      await go();
      const errors = page.getByRole('region', { name: 'Le formulaire contient des erreurs' });
      await expect(errors).toBeFocused();
      await expectAccessible(page);
      await page.keyboard.press('Tab');
      await page.keyboard.press('Enter');
      await expect(page.getByLabel('Transport', { exact: true })).toBeFocused();
      await page.keyboard.type('60,50');
      await expect(page.getByText(/Total :\s*60,50/)).toBeVisible();
      await page.keyboard.press('Enter');

      await expect(heading(page)).toBeFocused();
      await expect(heading(page)).toHaveText("Comment s'est passée votre visite ?");
      for (const criterion of [
        'Ambiance',
        'Restauration',
        'Accès',
        'Confort',
        'Rapport qualité-prix',
        'Accessibilité PMR',
      ]) {
        await page.keyboard.press('Tab');
        await page.keyboard.press('Space');
        const last = criterion === 'Accessibilité PMR' ? 5 : 3;
        for (let step = 0; step < last; step++) {
          await page.keyboard.press('ArrowRight');
        }
        await expect(
          page
            .getByRole('group', { name: criterion })
            .getByRole('radio', { name: last === 5 ? 'Je ne sais pas' : '4', exact: true }),
        ).toBeChecked();
      }
      await expectAccessible(page);
      await go();

      await expect(heading(page)).toHaveText('Racontez votre visite');
      await page.getByLabel(/Commentaire/).fill('<script>alert(1)</script>');
      await expectAccessible(page);
      await go();

      await expect(heading(page)).toHaveText('Relisez votre avis');
      await expect(page.getByText('Lille (non affichée)')).toBeVisible();
      await expect(page.getByText('<script>alert(1)</script>')).toBeVisible();
      await expectAccessible(page);
      await page.getByRole('button', { name: 'Publier mon avis' }).press('Enter');

      await expect(heading(page)).toHaveText('San Siro');
      const notice = page.getByText('Votre avis est publié.');
      await expect(notice).toBeFocused();
      expect(sent).toMatchObject({
        visitedOn: '2026-11-09',
        ratings: { ATMOSPHERE: 4, CATERING: 4, ACCESS: 4, COMFORT: 4, VALUE_FOR_MONEY: 4 },
        costs: { TRANSPORT: 60.5 },
        transport: 'TRAIN',
        departureCity: 'Lille',
      });
      expect(sent['ratings']).not.toHaveProperty('REDUCED_MOBILITY');

      await page.goBack();
      await expect(heading(page)).toHaveText("Conditions d'utilisation");
    });

    test('adds a photo, upright and without its position', async ({ page }) => {
      await page.route('**/api/stadiums/*/reviews', (route) =>
        route.request().method() === 'POST'
          ? route.fulfill({ status: 201, json: {} })
          : route.continue(),
      );
      const go = () => page.getByRole('button', { name: 'Continuer' }).press('Enter');
      await page.setViewportSize({ width: 320, height: 640 });
      await page.goto('stades/san-siro/avis');
      await page.getByLabel('Date de la visite').fill('2026-11-09');
      await go();
      await page.getByLabel('Billet').fill('0');
      await go();
      await expect(heading(page)).toHaveText("Comment s'est passée votre visite ?");
      for (const group of await page.getByRole('group').all()) {
        await group.getByRole('radio', { name: '4', exact: true }).check({ force: true });
      }
      await go();

      await expect(heading(page)).toHaveText('Racontez votre visite');
      const choosing = page.waitForEvent('filechooser');
      await page.getByRole('button', { name: 'Ajouter des photos' }).press('Enter');
      const chooser = await choosing;
      expect(chooser.isMultiple()).toBe(true);
      const { readFile } = await import('node:fs/promises');
      await chooser.setFiles([
        {
          name: 'portrait.jpg',
          mimeType: 'image/jpeg',
          buffer: await readFile('e2e/fixtures/portrait-gps.jpg'),
        },
        { name: 'faux.jpg', mimeType: 'image/jpeg', buffer: Buffer.from('<script>') },
      ]);
      await expect(
        page.getByText("faux.jpg : ce fichier n'est pas une image lisible."),
      ).toBeVisible();
      await expect(page.getByText('1 photo ajoutée.')).toBeVisible();
      await expect(page.getByLabel(/^Description/)).toBeFocused();
      const photo = await page
        .getByRole('group', { name: 'Photo 1' })
        .locator('img')
        .evaluate(async (image: HTMLImageElement) => {
          await image.decode();
          const canvas = document.createElement('canvas');
          canvas.width = image.naturalWidth;
          canvas.height = image.naturalHeight;
          const brush = canvas.getContext('2d')!;
          brush.drawImage(image, 0, 0);
          const file = await (await fetch(image.src)).arrayBuffer();
          return {
            size: [image.naturalWidth, image.naturalHeight],
            top: Array.from(brush.getImageData(80, 20, 1, 1).data),
            text: new TextDecoder('latin1').decode(file),
          };
        });
      expect(photo.size).toEqual([160, 240]);
      expect(photo.top[0]).toBeGreaterThan(photo.top[2]);
      expect(photo.text).not.toContain('Exif');
      await expectAccessible(page);

      await go();
      await expect(
        page.getByRole('region', { name: 'Le formulaire contient des erreurs' }),
      ).toBeFocused();
      await expectAccessible(page);
      await page.getByLabel(/^Description/).fill('motsansespace'.repeat(11));
      await go();
      await expect(heading(page)).toHaveText('Relisez votre avis');
      await expectAccessible(page);
      await page.getByRole('button', { name: 'Publier mon avis' }).press('Enter');
      await expect(page.getByText('Votre avis est publié.')).toBeFocused();
    });

    test('opens a photo of a review with the keyboard', async ({ page }) => {
      await page.route('**/api/stadiums/*/reviews/r1/photos/p1', (route) =>
        route.fulfill({ path: 'e2e/fixtures/portrait-gps.jpg', contentType: 'image/jpeg' }),
      );
      const photo = { id: 'p1', description: 'motsansespace'.repeat(11), thumbnail: null };
      await page.route('**/api/stadiums/*/reviews?*', (route) =>
        route.fulfill({
          json: {
            hasMore: false,
            reviews: [
              {
                id: 'r0',
                author: 'Marc62',
                visitedOn: '2026-11-09',
                publishedAt: '2026-11-12T10:00:00Z',
                rating: 4,
                ratings: [],
                totalCost: null,
                transport: null,
                comment: null,
                demo: false,
                photos: ['a', 'b'].map((id) => ({
                  ...photo,
                  id,
                  description: 'Autre',
                  width: 1,
                  height: 1,
                })),
              },
              {
                id: 'r1',
                author: 'Marc62',
                visitedOn: '2026-11-09',
                publishedAt: '2026-11-12T10:00:00Z',
                rating: 4,
                ratings: [],
                totalCost: null,
                transport: null,
                comment: null,
                demo: false,
                photos: [{ ...photo, width: 160, height: 240 }],
              },
            ],
          },
        }),
      );
      await page.setViewportSize({ width: 320, height: 640 });
      await page.goto('stades/san-siro');
      const thumbnail = page.getByRole('button', { name: /^Agrandir la photo 1 : mot/ });
      await thumbnail.press('Enter');
      const dialog = page.getByRole('dialog', { name: 'Photo 1 sur 1' });
      await expect(dialog.getByRole('img', { name: /^mot/ })).toBeVisible();
      await expect(dialog.getByRole('button', { name: 'Fermer' })).toBeFocused();
      await expectAccessible(page);
      await page.keyboard.press('Escape');
      await expect(dialog).toBeHidden();
      await expect(thumbnail).toBeFocused();
    });

    test('asks before leaving a review', async ({ page }) => {
      await page.goto('stades/san-siro');
      await page.getByRole('link', { name: 'Donner mon avis' }).click();
      const date = page.getByLabel('Date de la visite');
      await date.fill('2026-11-09');
      const question = page.getByRole('dialog', { name: 'Quitter sans publier ?' });
      const stay = page.getByRole('button', { name: 'Continuer mon avis' });

      await page.getByRole('button', { name: 'Quitter', exact: true }).press('Enter');
      await expect(question).toBeVisible();
      await expect(stay).toBeFocused();
      await expectAccessible(page);
      await page.keyboard.press('Escape');
      await expect(question).toBeHidden();
      await expect(page.getByRole('button', { name: 'Quitter', exact: true })).toBeFocused();

      for (let attempt = 0; attempt < 2; attempt++) {
        await page.evaluate(() => history.back());
        await expect(question).toBeVisible();
        await stay.press('Enter');
        await expect(question).toBeHidden();
        await expect(page).toHaveURL(/san-siro\/avis$/);
        await expect(date).toHaveValue('2026-11-09');
      }

      await page.getByRole('button', { name: 'Continuer' }).press('Enter');
      await expect(heading(page)).toHaveText('Combien avez-vous dépensé ?');
      await page.goBack();
      await expect(heading(page)).toHaveText('Quand y êtes-vous allé ?');
      await expect(date).toHaveValue('2026-11-09');

      await page.getByRole('button', { name: 'Quitter', exact: true }).press('Enter');
      await page.getByRole('button', { name: 'Quitter sans publier' }).press('Enter');
      await expect(heading(page)).toHaveText('San Siro');
    });

    test('keeps the ratings within a narrow screen', async ({ page }) => {
      await page.setViewportSize({ width: 320, height: 640 });
      await page.goto('stades/san-siro/avis');
      await page.getByLabel('Date de la visite').fill('2026-11-09');
      await page.getByRole('button', { name: 'Continuer' }).click();
      await page.getByLabel('Billet').fill('0');
      await expectAccessible(page);
      await page.getByRole('button', { name: 'Continuer' }).click();
      await expect(heading(page)).toHaveText("Comment s'est passée votre visite ?");
      await expectAccessible(page);
    });

    test('keeps the ratings readable in forced colors', async ({ page }) => {
      await page.emulateMedia({ forcedColors: 'active', colorScheme: 'dark' });
      await page.goto('stades/san-siro/avis');
      await page.getByLabel('Date de la visite').fill('2026-11-09');
      await page.getByRole('button', { name: 'Continuer' }).click();
      await page.getByLabel('Billet').fill('0');
      await page.getByRole('button', { name: 'Continuer' }).click();
      const choice = (rating: number) => page.locator(`#rating-ACCESS-${rating} + span`);
      await page.locator('#rating-ACCESS-3').press('Space');
      const pageText = await heading(page).evaluate((h1) => getComputedStyle(h1).color);
      const background = (rating: number) =>
        choice(rating).evaluate((box) => getComputedStyle(box).backgroundColor);

      await expect(choice(4)).toHaveCSS('color', pageText);
      expect(await background(3)).not.toBe(await background(4));
    });
  });

  test(
    'sends a visitor to sign in before reporting a review',
    { tag: '@demo' },
    async ({ page }) => {
      await page.goto('stades/stade-bollaert-delelis');
      await page.getByRole('link', { name: "Signaler l'avis de Demo-Famille" }).first().click();

      await expect(page.getByRole('heading', { level: 1 })).toHaveText('Se connecter');
      expect(new URL(page.url()).searchParams.get('retour')).toMatch(
        /^\/stades\/stade-bollaert-delelis\/avis\/[0-9a-f-]{36}\/signalement$/,
      );
    },
  );

  test.describe('review report with the session and the report simulated', () => {
    test.use({ serviceWorkers: 'block' });

    const axe = (page: import('@playwright/test').Page) =>
      new AxeBuilder({ page })
        .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
        .analyze();

    test.beforeEach(async ({ page }) => {
      await page.route('**/api/session', (route) =>
        route.fulfill({ json: { pseudo: 'Marc62', role: 'MEMBER', secondFactor: false } }),
      );
      await page.goto('stades/stade-bollaert-delelis');
    });

    test('reports a review with the keyboard only', { tag: '@demo' }, async ({ page }) => {
      let sent: unknown = null;
      await page.route('**/api/reviews/*/reports', (route) => {
        sent = route.request().postDataJSON();
        return route.fulfill({ status: 201 });
      });
      await page
        .getByRole('link', { name: /^Signaler l'avis/ })
        .first()
        .press('Enter');

      await expect(page.getByRole('heading', { level: 1 })).toHaveText('Signaler un avis');
      await expect(page.getByRole('region', { name: "L'avis concerné" })).toContainText('Demo-');
      expect((await axe(page)).violations).toEqual([]);
      const send = page.getByRole('button', { name: 'Envoyer le signalement' });
      await send.press('Enter');
      const errors = page.getByRole('region', { name: 'Le formulaire contient des erreurs' });
      await expect(errors).toBeFocused();
      expect((await axe(page)).violations).toEqual([]);
      await page.keyboard.press('Tab');
      await page.keyboard.press('Enter');
      await expect(page.getByRole('radio', { name: 'Faux avis' })).toBeFocused();
      await page.keyboard.press('ArrowUp');
      await expect(page.getByRole('radio', { name: 'Autre' })).toBeChecked();
      await page.keyboard.press('Tab');
      await expect(page.getByLabel('Précisions (obligatoire)')).toBeFocused();
      await page.keyboard.type('Copié sur un autre site');
      await send.press('Enter');

      await expect(page.getByText('Votre signalement est transmis à la modération.')).toBeFocused();
      expect(sent).toEqual({ reason: 'OTHER', details: 'Copié sur un autre site' });
    });

    test('keeps the reasons readable in forced colors', { tag: '@demo' }, async ({ page }) => {
      await page.emulateMedia({ forcedColors: 'active', colorScheme: 'dark' });
      await page
        .getByRole('link', { name: /^Signaler l'avis/ })
        .first()
        .click();
      const pageText = await page
        .getByRole('heading', { level: 1, name: 'Signaler un avis' })
        .evaluate((heading) => getComputedStyle(heading).color);

      expect(pageText).toBe('rgb(255, 255, 255)');
      for (const shown of ['Propos injurieux', 'Pourquoi signalez-vous cet avis ? (obligatoire)']) {
        await expect(page.getByText(shown)).toHaveCSS('color', pageText);
      }
    });

    test('keeps the report form within a narrow screen', { tag: '@demo' }, async ({ page }) => {
      await page.setViewportSize({ width: 320, height: 640 });
      await page
        .getByRole('link', { name: /^Signaler l'avis/ })
        .first()
        .click();
      await page.getByRole('radio', { name: 'Autre' }).check();

      expect((await axe(page)).violations).toEqual([]);
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(
        320,
      );
    });
  });

  test.describe('moderation with the API simulated', () => {
    test.use({ serviceWorkers: 'block' });

    const expectAccessible = async (page: import('@playwright/test').Page) => {
      const { violations } = await new AxeBuilder({ page })
        .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
        .analyze();
      expect(violations).toEqual([]);
      const width = page.viewportSize()!.width;
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(
        width,
      );
    };
    const decision = {
      id: 'd1',
      reviewId: 'r1',
      stadium: 'San Siro',
      outcome: 'HIDDEN',
      ground: 'FAKE',
      statement: 'Jamais venu au stade.',
      moderator: 'Sophie',
      erased: false,
      decidedAt: '2026-12-26T09:15:00Z',
    };

    test.beforeEach(async ({ page }) => {
      await page.route('**/api/session', (route) =>
        route.fulfill({ json: { pseudo: 'Sophie', role: 'MODERATOR', secondFactor: true } }),
      );
      await page.route('**/api/moderation/workspace', (route) => route.fulfill({ json: {} }));
      await page.route('**/api/moderation/queue?*', (route) =>
        route.fulfill({
          json: {
            total: 1,
            hasMore: false,
            reviews: [
              {
                id: 'r1',
                stadium: 'San Siro',
                excerpt: 'motsansespace'.repeat(9),
                firstReportedAt: '2026-12-20T10:00:00Z',
                reasons: [
                  { reason: 'OFFENSIVE', count: 3 },
                  { reason: 'PERSONAL_DATA', count: 1 },
                ],
              },
            ],
          },
        }),
      );
      await page.route('**/api/moderation/decisions?*', (route) =>
        route.fulfill({ json: { hasMore: false, decisions: [decision] } }),
      );
      await page.route('**/api/moderation/reviews/r1', (route) =>
        route.fulfill({
          json: {
            review: {
              id: 'r1',
              author: 'Marc62',
              visitedOn: '2026-11-09',
              publishedAt: '2026-11-12T10:00:00Z',
              rating: 1.5,
              ratings: [{ criterion: 'ATMOSPHERE', value: 1 }],
              totalCost: 42.5,
              transport: null,
              comment: 'motsansespace'.repeat(20),
              demo: false,
              photos: [],
              hidden: false,
            },
            stadium: 'San Siro',
            own: false,
            pendingReports: 4,
            reasons: [
              { reason: 'OFFENSIVE', count: 3, details: ['Attaque le personnel'] },
              { reason: 'PERSONAL_DATA', count: 1, details: [] },
            ],
            decisions: [{ ...decision, outcome: 'KEPT', ground: null }],
          },
        }),
      );
    });

    test('hides a review with the keyboard only', async ({ page }) => {
      let sent: unknown = null;
      await page.route('**/api/moderation/reviews/r1/decisions', (route) => {
        sent = route.request().postDataJSON();
        return route.fulfill({ status: 204 });
      });
      await page.goto('moderation');
      await expect(page.getByRole('link', { name: 'À traiter (1)' })).toBeVisible();
      await expectAccessible(page);
      await page.getByRole('link', { name: "Examiner l'avis sur San Siro" }).press('Enter');

      await expect(
        page.getByRole('heading', { name: 'Avis de Marc62 sur San Siro' }),
      ).toBeVisible();
      await expect(page).toHaveTitle('Avis signalé · Avis Stades');
      await expectAccessible(page);
      const hide = page.getByRole('button', { name: "Masquer l'avis" });
      await hide.press('Enter');
      await expect(
        page.getByRole('region', { name: 'Le formulaire contient des erreurs' }),
      ).toBeFocused();
      await expectAccessible(page);
      await page.keyboard.press('Tab');
      await page.keyboard.press('Enter');
      await expect(page.getByLabel('Motivation')).toBeFocused();
      await page.keyboard.type('Insulte le personnel.');
      await hide.press('Enter');

      await expect(page.getByText(/^\s*L'avis est masqué\./)).toBeFocused();
      expect(sent).toEqual({
        outcome: 'HIDDEN',
        ground: 'OFFENSIVE',
        statement: 'Insulte le personnel.',
        pendingReports: 4,
        lastDecision: 'd1',
      });
      await page.getByRole('link', { name: 'Traités' }).press('Enter');
      await expect(page.getByText('Masqué · faux avis')).toBeVisible();
      await expectAccessible(page);
    });

    test('fits the moderation within a narrow screen', async ({ page }) => {
      await page.setViewportSize({ width: 320, height: 640 });
      for (const [path, shown] of [
        ['moderation', 'San Siro'],
        ['moderation/traites', 'San Siro'],
        ['moderation/avis/r1', 'Votre décision'],
      ]) {
        await page.goto(path);
        await expect(page.getByRole('heading', { name: shown, exact: true })).toBeVisible();
        await expectAccessible(page);
      }
    });
  });

  test.describe('account deletion with the API simulated', () => {
    test.use({ serviceWorkers: 'block' });

    const axe = (page: import('@playwright/test').Page) =>
      new AxeBuilder({ page })
        .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
        .analyze();

    test('lets an administrator delete any review with the keyboard only', async ({ page }) => {
      const review = {
        id: 'r1',
        author: 'Marc62',
        visitedOn: '2026-11-09',
        publishedAt: '2026-11-12T10:00:00Z',
        rating: 1.5,
        ratings: [{ criterion: 'ACCESS', value: 2 }],
        totalCost: 42.5,
        transport: 'TRAIN',
        comment: 'Anticonstitutionnellement'.repeat(8),
        demo: false,
        photos: [],
      };
      const stadium = { slug: 'san-siro', name: 'San Siro' };
      let sent: unknown = null;
      await page.route('**/api/session', (route) =>
        route.fulfill({ json: { pseudo: 'Karim', role: 'ADMIN', secondFactor: true } }),
      );
      await page.route('**/api/admin/team', (route) => route.fulfill({ json: [] }));
      await page.route('**/api/stadiums/san-siro', (route) =>
        route.fulfill({
          json: {
            ...stadium,
            id: 's1',
            city: 'Milan',
            country: 'Italie',
            clubs: [],
            capacity: null,
            photo: null,
          },
        }),
      );
      await page.route('**/api/stadiums/s1/statistics', (route) =>
        route.fulfill({ json: { reviewCount: 0, rating: null, ratings: [], costs: null } }),
      );
      await page.route(/\/api\/stadiums\/s1\/reviews\?/, (route) =>
        route.fulfill({ json: { reviews: sent ? [] : [review], hasMore: false } }),
      );
      await page.route('**/api/admin/reviews/r1', (route) =>
        route.fulfill({
          json: { review: { ...review, hidden: false }, stadium, own: false, pendingReports: 2 },
        }),
      );
      await page.route('**/api/admin/reviews/r1/deletion', (route) => {
        sent = route.request().postDataJSON();
        return route.fulfill({ status: 204 });
      });
      await page.setViewportSize({ width: 320, height: 640 });
      await page.goto('stades/san-siro');

      await page.getByRole('link', { name: "Supprimer l'avis de Marc62" }).press('Enter');
      await expect(
        page.getByRole('heading', { name: 'Avis de Marc62 sur San Siro' }),
      ).toBeVisible();
      await expect(page).toHaveTitle('Supprimer un avis · Avis Stades');
      await expect(page.getByRole('link', { name: 'Voir les signalements' })).toBeVisible();
      expect((await axe(page)).violations).toEqual([]);
      expect(
        await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
      ).toBe(true);

      const remove = page.getByRole('button', { name: 'Supprimer définitivement' });
      await remove.press('Enter');
      await expect(
        page.getByRole('region', { name: 'Le formulaire contient des erreurs' }),
      ).toBeFocused();
      expect((await axe(page)).violations).toEqual([]);
      await page.getByLabel('Motif (obligatoire)').selectOption('OFFENSIVE');
      await page.getByLabel('Explication (obligatoire)').fill('Insulte le personnel.');
      await remove.press('Enter');
      const dialog = page.getByRole('dialog', {
        name: "Supprimer l'avis de Marc62 sur San Siro, visite du 9 novembre 2026 ?",
      });
      await expect(dialog.getByRole('button', { name: "Garder l'avis" })).toBeFocused();
      expect((await axe(page)).violations).toEqual([]);
      await page.keyboard.press('Tab');
      await page.keyboard.press('Enter');

      await expect(
        page.getByText(/^\s*L'avis est supprimé\. Son auteur est prévenu\./),
      ).toBeFocused();
      expect(sent).toEqual({ ground: 'OFFENSIVE', statement: 'Insulte le personnel.' });
    });

    test('deletes a review with the keyboard only', async ({ page }) => {
      await page.route('**/api/session', (route) =>
        route.fulfill({ json: { pseudo: 'Sophie', role: 'MEMBER', secondFactor: false } }),
      );
      const review = (id: string, stadium: string, changes = {}) => ({
        id,
        author: 'Sophie',
        visitedOn: '2026-10-18',
        publishedAt: '2026-10-20T10:00:00Z',
        rating: 2.4,
        ratings: [{ criterion: 'ACCESS', value: 4 }],
        totalCost: 146,
        transport: 'TRAIN',
        comment: 'Anticonstitutionnellement'.repeat(8),
        demo: false,
        photos: [],
        stadium: { slug: 'san-siro', name: stadium },
        departureCity: 'Lille',
        hidden: false,
        hiding: null,
        ...changes,
      });
      const hiding = {
        decidedAt: '2026-10-21T10:00:00Z',
        ground: 'OFFENSIVE',
        statement: 'Insulte le personnel.',
      };
      let left = [
        review('r1', 'San Siro'),
        review('r2', 'Parc des Princes', { hidden: true, hiding }),
      ];
      await page.route(/\/api\/account\/reviews\?offset=0$/, (route) =>
        route.fulfill({ json: { total: left.length, hasMore: false, reviews: left } }),
      );
      await page.route('**/api/account/reviews/*', (route) => {
        left = left.filter(({ id }) => !route.request().url().endsWith(id));
        return route.fulfill({ status: 204 });
      });
      await page.setViewportSize({ width: 320, height: 640 });
      await page.goto('mon-compte/avis');

      await expect(page.getByText('Insulte le personnel.')).toBeVisible();
      await page.getByText('Voir mon avis sur San Siro').focus();
      await page.keyboard.press('Enter');
      await expect(page.getByText('visible de vous seul').first()).toBeVisible();
      expect((await axe(page)).violations).toEqual([]);
      expect(
        await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
      ).toBe(true);

      await page.getByRole('button', { name: 'Supprimer mon avis sur San Siro' }).focus();
      await page.keyboard.press('Enter');
      const dialog = page.getByRole('dialog', { name: /^Supprimer votre avis sur San Siro/ });
      await expect(dialog.getByRole('button', { name: "Garder l'avis" })).toBeFocused();
      expect((await axe(page)).violations).toEqual([]);
      await page.keyboard.press('Tab');
      await page.keyboard.press('Enter');

      await expect(page.getByRole('status')).toContainText('Votre avis sur San Siro est supprimé.');
      await expect(page.getByRole('heading', { name: 'Parc des Princes' })).toBeFocused();
      await page.getByRole('button', { name: 'Supprimer mon avis sur Parc des Princes' }).click();
      await page.getByRole('dialog').getByRole('button', { name: 'Supprimer' }).click();
      await expect(page.getByText("Vous n'avez aucun avis.")).toBeFocused();
      expect((await axe(page)).violations).toEqual([]);
    });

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
