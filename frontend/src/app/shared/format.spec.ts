import { HttpErrorResponse } from '@angular/common/http';
import { describe, expect, it } from 'vitest';
import { errorMessage, label, money, statusTone, withDates } from './format';

describe('format', () => {
  it('turns codes into words', () => {
    expect(label('UNDER_REVIEW')).toBe('Under review');
    expect(label(undefined)).toBe('');
    expect(label('approvedAmount')).toBe('Approved amount');
  });

  it('shows the backend problem detail, or field errors', () => {
    const conflict = new HttpErrorResponse({ status: 409, error: { detail: 'Someone else is already working on it.', code: 'ALREADY_ASSIGNED' } });
    expect(errorMessage(conflict)).toBe('Someone else is already working on it.');
    const invalid = new HttpErrorResponse({ status: 400, error: { errors: { reason: 'must not be blank' } } });
    expect(errorMessage(invalid)).toBe('reason: must not be blank');
    expect(errorMessage(new HttpErrorResponse({ status: 0 }))).toContain('Cannot reach the server');
  });

  it('shows currency codes, since several markets use $', () => {
    expect(money(8000, 'SGD')).toContain('SGD');
    expect(money(null, 'SGD')).toBe('—');
  });

  it('formats timestamps inside messages', () => {
    expect(withDates('2026-12-10T08:31Z at Workshop')).not.toContain('T08:31Z');
  });

  it('colours statuses', () => {
    expect(statusTone('ACTION_REQUIRED')).toBe('warn');
    expect(statusTone('SETTLED')).toBe('good');
  });
});
