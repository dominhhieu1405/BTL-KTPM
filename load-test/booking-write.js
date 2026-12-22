import exec from 'k6/execution';
import { fail } from 'k6';
import { VUS, constantOptions, fixture, request, data, cleanupUsers, summary } from './lib/common.js';
const saved = fixture(true);
const SEATS = Number(__ENV.SEATS_PER_BOOKING || 8);
const BLOCKS = Math.floor((saved.writeSeatIds || []).length / SEATS);
const SHOWTIMES = Math.ceil(VUS / BLOCKS);
export const options = constantOptions(true);
export function setup() {
    if (!Number.isInteger(SEATS) || SEATS < 1 || SEATS > 8) fail('SEATS_PER_BOOKING must be from 1 to 8');
    if (!BLOCKS || (saved.writeShowtimeIds || []).length < 2 * SHOWTIMES) fail('Seed enough write showtimes and seats for VUS');
    cleanupUsers(saved.loadUsers);
}
export function traffic() {
    const vu = (exec.vu.idInTest - 1) % VUS;
    const user = saved.loadUsers[vu % saved.loadUsers.length];
    const first = (vu % BLOCKS) * SEATS;
    // Interrupted warm-up bookings must not hold seats needed by the measured phase.
    const offset = exec.scenario.name === 'measure' ? SHOWTIMES : 0;
    const booking = data(request('POST', '/api/v1/bookings', {
        showtimeId: saved.writeShowtimeIds[offset + Math.floor(vu / BLOCKS)],
        seatIds: saved.writeSeatIds.slice(first, first + SEATS)
    }, user.token, [201], 'booking'));
    if (booking && booking.bookingId)
        request('DELETE', '/api/v1/bookings/' + booking.bookingId, null, user.token, [204], 'cleanup', 'cleanup');
}
export function teardown() { cleanupUsers(saved.loadUsers); }
export function handleSummary(result) { return summary('booking-write', result); }
