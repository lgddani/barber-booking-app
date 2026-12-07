import { Routes } from '@angular/router';
import { authGuard } from './core/auth/auth.guard';
import { HomeRedirectComponent } from './core/auth/home-redirect/home-redirect.component';

export const routes: Routes = [
  {
    path: 'login',
    loadComponent: () => import('./features/auth/login/login.component').then((m) => m.LoginComponent)
  },
  {
    path: 'register',
    loadComponent: () => import('./features/auth/register/register.component').then((m) => m.RegisterComponent)
  },
  {
    path: '',
    pathMatch: 'full',
    canActivate: [authGuard],
    component: HomeRedirectComponent
  },
  { path: '**', redirectTo: 'login' }
];
