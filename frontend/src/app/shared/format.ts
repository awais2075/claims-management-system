import { HttpErrorResponse } from '@angular/common/http';
import { Problem } from '../core/models';

/** "UNDER_REVIEW" -> "Under review". */
export function label(code: string | null | undefined): string {
  if (!code) return '';
  // UNDER_REVIEW and approvedAmount both become words.
  const words = code.replace(/([a-z])([A-Z])/g, '$1 $2').toLowerCase().replace(/_/g, ' ');
  return words.charAt(0).toUpperCase() + words.slice(1);
}

export function money(amount: number | null | undefined, currency: string): string {
  if (amount === null || amount === undefined) return '—';
  // Currency code, not symbol: several markets use "$".
  return new Intl.NumberFormat('en-SG', { style: 'currency', currency, currencyDisplay: 'code' }).format(amount);
}

export function dateTime(value: string | null | undefined): string {
  if (!value) return '—';
  return new Intl.DateTimeFormat('en-SG', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value));
}

export function date(value: string | null | undefined): string {
  if (!value) return '—';
  return new Intl.DateTimeFormat('en-SG', { dateStyle: 'medium' }).format(new Date(value));
}

/** Formats any ISO timestamps inside a message, e.g. a survey visit time. */
export function withDates(text: string): string {
  return text.replace(/\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2}(\.\d+)?)?(Z|[+-]\d{2}:\d{2})/g, (iso) => dateTime(iso));
}

/** Whole days since a time, e.g. a claim's age. */
export function daysSince(value: string): number {
  return Math.floor((Date.now() - new Date(value).getTime()) / 86_400_000);
}

/** A readable message from a backend problem response (RFC 9457). */
export function errorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    const problem = error.error as Problem | null;
    if (problem?.errors) {
      return Object.entries(problem.errors).map(([field, message]) => `${field}: ${message}`).join('; ');
    }
    if (problem?.detail) return problem.detail;
    if (error.status === 0) return 'Cannot reach the server. Is the backend running?';
    if (error.status === 403) return 'You do not have permission to do this.';
    if (error.status === 404) return 'Not found.';
    return `Request failed (${error.status}).`;
  }
  return 'Something went wrong.';
}

/** Colour family for a customer-facing status. */
export function statusTone(status: string): string {
  switch (status) {
    case 'SUBMITTED':
      return 'info';
    case 'IN_PROGRESS':
      return 'progress';
    case 'ACTION_REQUIRED':
      return 'warn';
    case 'SETTLED':
      return 'good';
    case 'REJECTED':
      return 'bad';
    default:
      return 'muted';
  }
}
