import exec from 'k6/execution';
import { check, fail, sleep } from 'k6';
import { constantOptions, fixture, request, data, summary } from './lib/common.js';
const saved = fixture(true);
export const options = constantOptions();
export function setup() {
    if (!saved.listUsers || !saved.listUsers.length) fail('Seed users with existing bookings');
}
export function traffic() {
    const user = saved.listUsers[(exec.vu.idInTest - 1) % saved.listUsers.length];
    const response = request('GET', '/api/v1/bookings', null, user.token);
    check(response, { 'All bookings returned': r => (data(r) || []).length === saved.bookingsPerListUser },
        { phase: exec.scenario.name });
    sleep(0.1);
}
export function handleSummary(result) { return summary('booking-list', result); }
