import { chromium, devices } from '@playwright/test';

const RUNS = 3;
const MAX_MILLISECONDS = 2000;
const MAX_BYTES = 1_000_000;
const SLOW_4G = {
  offline: false,
  latency: 150,
  downloadThroughput: 200_000,
  uploadThroughput: 93_750,
};

const address =
  process.argv[2] ?? 'http://localhost:8080/avis-stades/stades/stade-bollaert-delelis';

/** Opens the page once on a phone with an empty cache; measures until the ratings are visible. */
async function measure(browser) {
  const context = await browser.newContext({ ...devices['Pixel 7'], serviceWorkers: 'block' });
  const page = await context.newPage();
  const network = await context.newCDPSession(page);
  await network.send('Network.enable');
  await network.send('Network.emulateNetworkConditions', SLOW_4G);
  let bytes = 0;
  network.on('Network.loadingFinished', (request) => (bytes += request.encodedDataLength));
  await page.goto(address, { waitUntil: 'commit' });
  await page
    .locator('app-stadium-figures')
    .getByText(/\d sur 5/)
    .first()
    .waitFor();
  const milliseconds = Math.round(await page.evaluate(() => performance.now()));
  await page.waitForLoadState('networkidle');
  await context.close();
  return { milliseconds, bytes };
}

const browser = await chromium.launch();
const runs = [];
for (let run = 0; run < RUNS; run++) {
  runs.push(await measure(browser));
}
await browser.close();

runs.sort((a, b) => a.milliseconds - b.milliseconds);
const median = runs[Math.floor(RUNS / 2)];
const heaviest = Math.max(...runs.map((run) => run.bytes));
console.log(`Ratings visible: ${runs.map((run) => run.milliseconds).join(', ')} ms`);
console.log(`Median ${median.milliseconds} ms, ${Math.round(heaviest / 1000)} kB transferred`);
if (median.milliseconds >= MAX_MILLISECONDS || heaviest >= MAX_BYTES) {
  console.error(`Over the limit of ${MAX_MILLISECONDS} ms or ${MAX_BYTES / 1000} kB`);
  process.exitCode = 1;
}
