import { test } from 'node:test';
import assert from 'node:assert/strict';
import { formatTicketPrice } from '../src/utils/format.ts';

test('a zero ticket price is shown as free, paid prices keep the currency format', () => {
  assert.equal(formatTicketPrice(0), 'Miễn phí');
  assert.match(formatTicketPrice(150000), /^150\.000\s?đ$/);
});
