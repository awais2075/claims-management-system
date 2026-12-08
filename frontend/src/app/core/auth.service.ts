import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { LoginResponse, Me } from './models';

const TOKEN_KEY = 'claims.token';
const USER_KEY = 'claims.user';
/** Refresh this long before the token expires. */
const REFRESH_MARGIN_MS = 5 * 60 * 1000;

/**
 * Signs people in against POST /api/auth/login and keeps the token for this browser tab
 * (sessionStorage: closing the tab signs out). Refreshes the token shortly before it expires.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private refreshTimer?: ReturnType<typeof setTimeout>;

  readonly user = signal<Me | null>(readUser());
  readonly isSignedIn = computed(() => this.user() !== null && this.token() !== null);
  readonly isClaimant = computed(() => this.user()?.userType === 'CLAIMANT');
  readonly isStaff = computed(() => this.user()?.userType === 'STAFF');
  /** Markets where the person is a supervisor, e.g. ['SG'] for SG_SUPERVISOR. */
  readonly supervisedMarkets = computed(() => marketsWithRole(this.user(), 'SUPERVISOR'));
  readonly isSupervisor = computed(() => this.supervisedMarkets().length > 0);
  /** Markets where the person holds any staff role. */
  readonly staffMarkets = computed(() =>
    [...new Set((this.user()?.roles ?? []).filter((r) => r.includes('_')).map((r) => r.split('_')[0]))].sort(),
  );

  constructor() {
    const expiresAt = this.user()?.tokenExpiresAt;
    if (expiresAt && new Date(expiresAt).getTime() <= Date.now()) {
      this.clear();
    } else if (expiresAt) {
      this.scheduleRefresh(expiresAt);
    }
  }

  token(): string | null {
    return sessionStorage.getItem(TOKEN_KEY);
  }

  async login(email: string, password: string): Promise<void> {
    const response = await firstValueFrom(this.http.post<LoginResponse>('/api/auth/login', { email, password }));
    this.store(response);
  }

  logout(): void {
    this.clear();
    void this.router.navigate(['/login']);
  }

  /** Where each kind of user starts. */
  homeRoute(): string {
    if (this.isClaimant()) return '/my-claims';
    if (this.isSupervisor()) return '/supervisor';
    return '/work';
  }

  private async refresh(): Promise<void> {
    try {
      this.store(await firstValueFrom(this.http.post<LoginResponse>('/api/auth/refresh', {})));
    } catch {
      this.logout();
    }
  }

  private store(response: LoginResponse): void {
    sessionStorage.setItem(TOKEN_KEY, response.accessToken);
    sessionStorage.setItem(USER_KEY, JSON.stringify(response.user));
    this.user.set(response.user);
    this.scheduleRefresh(response.expiresAt);
  }

  private scheduleRefresh(expiresAt: string): void {
    clearTimeout(this.refreshTimer);
    const delay = Math.max(new Date(expiresAt).getTime() - Date.now() - REFRESH_MARGIN_MS, 10_000);
    this.refreshTimer = setTimeout(() => void this.refresh(), delay);
  }

  private clear(): void {
    clearTimeout(this.refreshTimer);
    sessionStorage.removeItem(TOKEN_KEY);
    sessionStorage.removeItem(USER_KEY);
    this.user.set(null);
  }
}

function readUser(): Me | null {
  const raw = sessionStorage.getItem(USER_KEY);
  return raw ? (JSON.parse(raw) as Me) : null;
}

export function marketsWithRole(user: Me | null, role: string): string[] {
  return (user?.roles ?? []).filter((r) => r.endsWith('_' + role)).map((r) => r.split('_')[0]).sort();
}
