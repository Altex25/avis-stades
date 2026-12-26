import http from 'k6/http';
import { check, sleep } from 'k6';

const SEARCHES = ['lens', 'madrid', 'italie', 'inter meazza', 'munchen', 'xyz'];

export const options = {
  vus: 200,
  duration: '1m',
  thresholds: {
    http_req_duration: ['p(95)<800'],
    http_req_failed: ['rate<0.01'],
  },
};

/** Searches a stadium like a visitor who types a word, then reads the results for a second. */
export default function () {
  const search = SEARCHES[Math.floor(Math.random() * SEARCHES.length)];
  const response = http.get(`${__ENV.BASE_URL}/api/stadiums?q=${encodeURIComponent(search)}`, {
    tags: { name: 'stadium search' },
  });
  check(response, { 'is a 200': (answer) => answer.status === 200 });
  sleep(1);
}
