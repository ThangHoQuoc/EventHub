import { test } from 'node:test';
import assert from 'node:assert/strict';
import { formatRemaining, holdWindow, paymentOutcome, secondsUntil } from '../src/utils/paymentHold.ts';

const now = Date.parse('2026-12-01T10:00:00Z');

test('countdown is computed from the server deadline and never goes negative', () => {
  assert.equal(secondsUntil('2026-12-01T10:15:00Z', now), 900);
  assert.equal(secondsUntil('2026-12-01T09:59:00Z', now), 0);
  assert.equal(secondsUntil(undefined, now), null);
  assert.equal(secondsUntil('not a date', now), null);
  assert.equal(formatRemaining(605), '10:05');
});

test('a new VNPay link needs at least two minutes of hold left', () => {
  assert.equal(holdWindow(900), 'open');
  assert.equal(holdWindow(120), 'open');
  assert.equal(holdWindow(119), 'closing');
  assert.equal(holdWindow(0), 'expired');
  assert.equal(holdWindow(null), 'unknown');
});

test('refund outcome wins so a paid customer is never told to pay again', () => {
  assert.equal(paymentOutcome('EXPIRED', true), 'refund');
  assert.equal(paymentOutcome('CONFIRMED', true), 'refund');
  assert.equal(paymentOutcome('CONFIRMED', false), 'success');
  assert.equal(paymentOutcome('EXPIRED'), 'failed');
  assert.equal(paymentOutcome('PENDING_PAYMENT'), 'processing');
  assert.equal(paymentOutcome(undefined), 'processing');
});
