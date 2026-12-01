import { test } from 'node:test';
import assert from 'node:assert/strict';
import { refundActions, refundPolicyDescription, refundPolicyLabel, refundStatusLabel } from '../src/utils/refundState.ts';
import { bookingStatusLabel, paymentResultStatus } from '../src/utils/bookingState.ts';

test('admin actions follow the refund state machine', () => {
  assert.deepEqual(refundActions('REQUESTED', 'CUSTOMER_REQUEST'), { approve: true, reject: true, retry: false, markSucceeded: false });
  assert.equal(refundActions('REQUESTED', 'EVENT_CANCELLED').reject, false, 'mandatory refunds cannot be rejected');
  assert.equal(refundActions('FAILED', 'NO_INVENTORY').retry, true);
  assert.equal(refundActions('SUCCEEDED', 'CUSTOMER_REQUEST').markSucceeded, false);
  assert.equal(refundActions('REJECTED', 'CUSTOMER_REQUEST').approve, false);
});

test('policy texts and labels', () => {
  assert.equal(refundPolicyLabel(undefined), 'Không hoàn khi đổi ý');
  assert.match(refundPolicyDescription('STANDARD'), /50%/);
  assert.equal(refundStatusLabel('SUCCEEDED'), 'Đã hoàn');
});

test('refunded booking is labelled and never counted as a successful payment result', () => {
  assert.equal(bookingStatusLabel('REFUNDED'), 'Đã hoàn vé');
  assert.equal(paymentResultStatus('REFUNDED'), 'failed');
});
