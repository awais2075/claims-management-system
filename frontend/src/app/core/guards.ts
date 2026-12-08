import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

/** Signed in at all; otherwise to the sign-in page. */
export const signedIn: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.isSignedIn() || inject(Router).createUrlTree(['/login']);
};

export const claimantOnly: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.isClaimant() || inject(Router).createUrlTree([auth.homeRoute()]);
};

export const staffOnly: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.isStaff() || inject(Router).createUrlTree([auth.homeRoute()]);
};

/** The menu only hides screens; the backend checks every call against the person's roles. */
export const supervisorOnly: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.isSupervisor() || inject(Router).createUrlTree([auth.homeRoute()]);
};
