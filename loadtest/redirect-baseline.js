import http from 'k6/http';
import { check } from 'k6';

// Redirect baseline: closed model, VUS virtual users with no think time, so the result is the
// throughput the cluster sustains and the latency at that load. Links are lt1..ltIDS (seeded by
// loadtest/baseline/run.sh). IDS=20 is a hot set that stays cached; IDS=2000 after a Redis flush
// makes the first visit to each link a cache miss.
const BASE_URL = __ENV.BASE_URL || 'http://nginx';
const IDS = parseInt(__ENV.IDS || '20', 10);

export const options = {
  scenarios: {
    redirects: {
      executor: 'constant-vus',
      vus: parseInt(__ENV.VUS || '50', 10),
      duration: __ENV.DURATION || '60s',
    },
  },
  summaryTrendStats: ['min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
  thresholds: {
    http_req_failed: ['rate<0.01'],
  },
};

export default function () {
  const id = `lt${1 + Math.floor(Math.random() * IDS)}`;
  const res = http.get(`${BASE_URL}/${id}`, { redirects: 0, tags: { name: 'redirect' } });
  check(res, { 'is 302': (r) => r.status === 302 });
}
