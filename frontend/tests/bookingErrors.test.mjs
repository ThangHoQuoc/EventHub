import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ApiError } from '../src/api/client.ts';
import { bookingErrorMessage } from '../src/utils/bookingErrors.ts';

test('booking limit errors are explained in Vietnamese', () => {
  assert.match(bookingErrorMessage(new ApiError('Ticket limit', 400, 1018), 'x'), /số vé tối đa/);
  assert.match(bookingErrorMessage(new ApiError('Pending', 409, 1019), 'x'), /đơn chờ thanh toán/);
  assert.match(bookingErrorMessage(new ApiError('Blocked', 403, 1020), 'x'), /24 giờ/);
  assert.match(bookingErrorMessage(new ApiError('Slow down', 429, 1021), 'x'), /quá nhanh/);
});

test('other errors keep their message or the fallback', () => {
  assert.equal(bookingErrorMessage(new ApiError('Event not found', 404, 1010), 'x'), 'Event not found');
  assert.equal(bookingErrorMessage('boom', 'fallback'), 'fallback');
});
