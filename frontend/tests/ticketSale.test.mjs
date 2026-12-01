import { test } from 'node:test';
import assert from 'node:assert/strict';
import { buildTicketPayload, isOnSale, minimumQuantity, saleStatusLabel } from '../src/utils/ticketSaleState.ts';
import { canLeaveWaitlist, waitlistPositionLabel } from '../src/utils/waitlistState.ts';
import { bookingErrorMessage } from '../src/utils/bookingErrors.ts';
import { ApiError } from '../src/api/client.ts';

const base = { name: ' VIP ', description: '', price: '100000', quantity: '50', saleStartAt: '', saleEndAt: '', hidden: false, salesPaused: false };

test('new ticket type payload omits empty sale window and pause flag', () => {
  const result = buildTicketPayload(base);
  assert.deepEqual(result, { payload: { name: 'VIP', description: '', price: 100000, quantity: 50, hidden: false } });
});

test('sale window must be ordered and end before the event ends', () => {
  assert.match(buildTicketPayload({ ...base, saleStartAt: '2030-01-02T10:00', saleEndAt: '2030-01-01T10:00' }).error, /trước giờ đóng bán/);
  assert.match(buildTicketPayload({ ...base, saleEndAt: '2030-01-05T10:00' }, undefined, '2030-01-04T00:00:00Z').error, /kết thúc sự kiện/);
  const ok = buildTicketPayload({ ...base, saleStartAt: '2030-01-01T10:00', saleEndAt: '2030-01-02T10:00' });
  assert.ok(ok.payload.saleStartAt < ok.payload.saleEndAt);
});

test('editing after publish cannot go below sold + held + offered and sends the pause flag', () => {
  const editing = { soldQuantity: 40, offeredQuantity: 5 };
  assert.equal(minimumQuantity(editing), 45);
  assert.match(buildTicketPayload({ ...base, quantity: '44' }, editing).error, /45/);
  assert.equal(buildTicketPayload({ ...base, quantity: '45', salesPaused: true }, editing).payload.salesPaused, true);
});

test('invalid price and quantity are rejected; free tickets allowed', () => {
  assert.ok('error' in buildTicketPayload({ ...base, price: '-1' }));
  assert.ok('error' in buildTicketPayload({ ...base, price: '' }));
  assert.ok('error' in buildTicketPayload({ ...base, quantity: '1.5' }));
  assert.equal(buildTicketPayload({ ...base, price: '0' }).payload.price, 0);
});

test('sale status labels and on-sale check', () => {
  assert.equal(saleStatusLabel('PAUSED'), 'Tạm dừng');
  assert.equal(saleStatusLabel(undefined), 'Đang bán');
  assert.equal(isOnSale({}), true);
  assert.equal(isOnSale({ saleStatus: 'NOT_STARTED' }), false);
});

test('waitlist leave and position helpers', () => {
  assert.equal(canLeaveWaitlist({ status: 'WAITING' }), true);
  assert.equal(canLeaveWaitlist({ status: 'OFFERED' }), true);
  assert.equal(canLeaveWaitlist({ status: 'CONVERTED' }), false);
  assert.equal(waitlistPositionLabel({ status: 'WAITING', position: 1 }), 'Bạn là người kế tiếp trong hàng chờ');
  assert.equal(waitlistPositionLabel({ status: 'WAITING', position: 4 }), 'Vị trí thứ 4 trong hàng chờ');
  assert.equal(waitlistPositionLabel({ status: 'OFFERED', position: 1 }), '');
});

test('phase 4 error codes have Vietnamese messages', () => {
  for (const code of [1031, 1032, 1033, 1034, 1035, 1036, 1037, 1038]) {
    const message = bookingErrorMessage(new ApiError('server text', 400, code), 'fallback');
    assert.notEqual(message, 'server text', `code ${code}`);
  }
});
