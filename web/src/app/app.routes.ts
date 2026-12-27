import { Routes } from '@angular/router';
import { authGuard } from './core/auth/auth.guard';
import { Home } from './features/home/home';

export const routes: Routes = [
  { path: '', component: Home },
  {
    path: 'dashboard',
    canActivate: [authGuard],
    loadComponent: () => import('./features/dashboard/dashboard').then((m) => m.Dashboard),
  },
  {
    path: 'accounts',
    canActivate: [authGuard],
    loadComponent: () => import('./features/accounts/account-list').then((m) => m.AccountList),
  },
  {
    path: 'accounts/:id',
    canActivate: [authGuard],
    loadComponent: () => import('./features/accounts/account-detail').then((m) => m.AccountDetail),
  },
  {
    path: 'transfers/new',
    canActivate: [authGuard],
    loadComponent: () => import('./features/transfers/transfer-new').then((m) => m.TransferNew),
  },
  {
    path: 'transfers/:id',
    canActivate: [authGuard],
    loadComponent: () =>
      import('./features/transfers/transfer-detail').then((m) => m.TransferDetail),
  },
  {
    path: 'bulk-transfers/new',
    canActivate: [authGuard],
    loadComponent: () =>
      import('./features/bulk-transfers/bulk-transfer-new').then((m) => m.BulkTransferNew),
  },
  {
    path: 'bulk-transfers/:id',
    canActivate: [authGuard],
    loadComponent: () =>
      import('./features/bulk-transfers/bulk-transfer-detail').then((m) => m.BulkTransferDetail),
  },
  {
    path: 'transactions',
    canActivate: [authGuard],
    loadComponent: () =>
      import('./features/transactions/transaction-list').then((m) => m.TransactionList),
  },
  {
    path: 'profile',
    canActivate: [authGuard],
    loadComponent: () => import('./features/profile/profile').then((m) => m.Profile),
  },
  { path: '**', redirectTo: '' },
];
