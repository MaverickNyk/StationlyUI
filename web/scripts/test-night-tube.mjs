import assert from 'node:assert/strict';
import { nightTubeTonight } from '../src/static/js/night-tube.js';

const at = (iso, windows, live) => nightTubeTonight(new Date(iso), windows, live).headline;
/** Midday to midday, the way Tube drivers' strikes run. */
const strike = (day) => [{ startsAt: `${day}T12:00:00Z`, endsAt: new Date(Date.parse(`${day}T12:00:00Z`) + 86_400_000).toISOString() }];
const cases = [
    ['a Tuesday', at('2026-12-29T16:00:00Z'), /^No Night Tube tonight/],
    ['a Friday afternoon', at('2027-02-05T16:00:00Z'), /^Yes/],
    ['02:00 on Saturday is still Friday night', at('2027-02-06T02:00:00Z'), /^Yes/],
    ['02:00 on Sunday is still Saturday night', at('2027-02-07T02:00:00Z'), /^Yes/],
    ['02:00 on Friday is still Thursday night', at('2027-02-05T02:00:00Z'), /^No/],
    ['summer time, 23:30 UTC on Friday', at('2027-07-02T23:30:00Z'), /^Yes/],
    ['Boxing Day Saturday', at('2026-12-26T20:00:00Z'), /Christmas/],
    ["New Year's Eve", at('2026-12-31T20:00:00Z'), /New Year's Eve/],
    ["New Year's Day Friday", at('2027-01-01T20:00:00Z'), /Check TfL/],
    ['a strike from noon that day', at('2027-02-26T09:00:00Z', strike('2027-02-26')), /strike/],
    ['a strike that ends at noon, before the night', at('2027-02-26T09:00:00Z', strike('2027-02-25')), /^Yes/],
    ['a strike from noon tomorrow, after the night', at('2027-02-26T23:30:00Z', strike('2027-02-27')), /^Yes/],
    ['a strike starting late tonight, seen in the morning', at('2027-02-26T09:00:00Z', [{ startsAt: '2027-02-26T22:30:00Z', endsAt: '2027-02-27T22:30:00Z' }]), /strike/],
    ['a strike still on at 02:00', at('2027-02-27T02:00:00Z', strike('2027-02-26')), /strike/],
    ["a strike on New Year's Eve", at('2027-12-31T18:00:00Z', strike('2027-12-31')), /all-night Tube may not run/],
    ['strikes feed down on a Friday', at('2027-02-05T16:00:00Z', null), /could not check for strikes/],
    ['strikes feed down on a Tuesday changes nothing', at('2027-02-02T16:00:00Z', null), /^No Night Tube/],
    ['lines disrupted on a Friday', at('2027-02-05T23:30:00Z', [], { tone: 'red', disrupted: 2, total: 6 }), /but 2 of 6 lines are disrupted now/],
];
assert.equal(nightTubeTonight(new Date('2027-02-05T23:30:00Z'), [], { tone: 'red', disrupted: 2, total: 6 }).tone, 'red');
assert.equal(nightTubeTonight(new Date('2027-02-05T16:00:00Z'), null).tone, 'amber');
for (const [name, got, want] of cases) { assert.match(got, want, name); console.log(`  ok  night tube: ${name}`); }
