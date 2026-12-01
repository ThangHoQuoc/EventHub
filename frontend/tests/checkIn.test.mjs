import { test } from 'node:test';
import assert from 'node:assert/strict';
import { canUndo, checkInProgress, checkInView, classifyScanInput, formatTicketCode, shortTicketCode } from '../src/utils/checkIn.ts';

test('signed QR payloads go to qrPayload, anything else is a typed ticket code', () => {
  assert.deepEqual(classifyScanInput(' 3f6c1a52-0d7b.evt-ai.2.AbC_d-123 '), { qrPayload: '3f6c1a52-0d7b.evt-ai.2.AbC_d-123' });
  assert.deepEqual(classifyScanInput('abcd-efgh-jk'), { ticketCode: 'abcd-efgh-jk' });
  assert.deepEqual(classifyScanInput('EVENTHUB|TICKET|EVH-1-1'), { ticketCode: 'EVENTHUB|TICKET|EVH-1-1' });
  assert.deepEqual(classifyScanInput('a..b.c'), { ticketCode: 'a..b.c' });
  assert.equal(classifyScanInput('   '), null);
});

test('only OK admits the guest; every result has a distinct colour family', () => {
  assert.equal(checkInView('OK').admit, true);
  assert.equal(checkInView('OK').tone, 'success');
  for (const code of ['ALREADY_USED', 'WRONG_EVENT', 'CANCELLED', 'NOT_FOUND', 'INVALID_QR', 'TOO_EARLY', 'EVENT_CLOSED', 'UNDONE']) {
    assert.equal(checkInView(code).admit, false, code);
    assert.notEqual(checkInView(code).tone, 'success', code);
  }
  assert.equal(checkInView('WRONG_EVENT').tone, 'warning');
  assert.equal(checkInView('ALREADY_USED').tone, 'danger');
});

test('ticket codes are grouped for reading and the short form is the first 10 characters', () => {
  assert.equal(formatTicketCode('ABCDEFGHJK0123456789ABCDEF'), 'ABCD-EFGH-JK01-2345-6789-ABCD-EF');
  assert.equal(shortTicketCode('abcdefghjk0123456789abcdef'), 'ABCDE-FGHJK');
  assert.equal(formatTicketCode(undefined), '');
});

test('undo is offered only before the deadline', () => {
  const now = Date.parse('2026-12-01T10:00:00Z');
  assert.equal(canUndo('2026-12-01T10:04:59Z', now), true);
  assert.equal(canUndo('2026-12-01T09:59:59Z', now), false);
  assert.equal(canUndo(undefined, now), false);
});

test('progress is a bounded percentage', () => {
  assert.equal(checkInProgress(0, 0), 0);
  assert.equal(checkInProgress(1, 3), 33);
  assert.equal(checkInProgress(5, 4), 100);
});
