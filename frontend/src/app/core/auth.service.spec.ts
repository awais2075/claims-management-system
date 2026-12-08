import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { AuthService, marketsWithRole } from './auth.service';
import { LoginResponse, Me } from './models';

function response(user: Partial<Me>): LoginResponse {
  const expiresAt = new Date(Date.now() + 3600_000).toISOString();
  return {
    accessToken: 'token-1',
    tokenType: 'Bearer',
    expiresIn: 3600,
    expiresAt,
    user: { id: 'u1', email: 'x@example.com', fullName: 'X', userType: 'STAFF', homeMarket: 'SG', roles: [], tokenExpiresAt: expiresAt, ...user },
  };
}

describe('AuthService', () => {
  let auth: AuthService;
  let http: HttpTestingController;

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'login', children: [] }])] });
    auth = TestBed.inject(AuthService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('sends supervisors to the load board, other staff to the work queue, claimants to their claims', async () => {
    const supervisor = auth.login('s@example.com', 'pw');
    http.expectOne('/api/auth/login').flush(response({ roles: ['SG_SUPERVISOR', 'SG_REVIEWER'] }));
    await supervisor;
    expect(auth.token()).toBe('token-1');
    expect(auth.isSupervisor()).toBe(true);
    expect(auth.supervisedMarkets()).toEqual(['SG']);
    expect(auth.homeRoute()).toBe('/supervisor');

    const reviewer = auth.login('r@example.com', 'pw');
    http.expectOne('/api/auth/login').flush(response({ roles: ['SG_REVIEWER', 'MY_REVIEWER'] }));
    await reviewer;
    expect(auth.staffMarkets()).toEqual(['MY', 'SG']);
    expect(auth.homeRoute()).toBe('/work');

    const claimant = auth.login('c@example.com', 'pw');
    http.expectOne('/api/auth/login').flush(response({ userType: 'CLAIMANT', roles: ['CLAIMANT'] }));
    await claimant;
    expect(auth.homeRoute()).toBe('/my-claims');
  });

  it('forgets the token on sign-out', async () => {
    const login = auth.login('c@example.com', 'pw');
    http.expectOne('/api/auth/login').flush(response({ userType: 'CLAIMANT', roles: ['CLAIMANT'] }));
    await login;
    auth.logout();
    expect(auth.token()).toBeNull();
    expect(auth.isSignedIn()).toBe(false);
  });

  it('reads markets for a role', () => {
    expect(marketsWithRole({ roles: ['SG_SUPERVISOR', 'MY_REVIEWER', 'PH_SUPERVISOR'] } as Me, 'SUPERVISOR')).toEqual(['PH', 'SG']);
  });
});
