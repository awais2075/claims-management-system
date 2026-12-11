import { inject } from '@angular/core';
import { Router, Routes } from '@angular/router';
import { AuthService } from './core/auth.service';
import { claimantOnly, signedIn, staffOnly, supervisorOnly } from './core/guards';

export const routes: Routes = [
  { path: 'login', loadComponent: () => import('./pages/login/login').then((m) => m.LoginPage) },
  {
    path: '',
    canActivate: [signedIn],
    children: [
      {
        path: '',
        pathMatch: 'full',
        redirectTo: () => inject(Router).parseUrl(inject(AuthService).homeRoute()),
      },
      // Claimants
      {
        path: 'my-claims',
        canActivate: [claimantOnly],
        loadComponent: () => import('./pages/claimant/my-claims').then((m) => m.MyClaimsPage),
      },
      {
        path: 'my-claims/new',
        canActivate: [claimantOnly],
        loadComponent: () => import('./pages/claimant/new-claim').then((m) => m.NewClaimPage),
      },
      // Staff
      {
        path: 'work',
        canActivate: [staffOnly],
        loadComponent: () => import('./pages/staff/work-queue').then((m) => m.WorkQueuePage),
      },
      {
        path: 'approval-limits',
        canActivate: [staffOnly],
        loadComponent: () => import('./pages/staff/approval-limits').then((m) => m.ApprovalLimitsPage),
      },
      // Supervisors
      {
        path: 'supervisor',
        canActivate: [supervisorOnly],
        loadComponent: () => import('./pages/supervisor/load-board').then((m) => m.LoadBoardPage),
      },
      // Everyone: what each person sees on the claim depends on who they are.
      {
        path: 'claims/:id',
        loadComponent: () => import('./pages/claim/claim-detail').then((m) => m.ClaimDetailPage),
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
