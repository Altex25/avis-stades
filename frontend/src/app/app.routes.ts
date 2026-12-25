import { Routes } from '@angular/router';
import { Home } from './home/home';
import { Register } from './account/register';
import { Login } from './account/login';
import { VerifyEmail } from './account/verify-email';
import { ResendLink } from './account/resend-link';
import { TermsOfUse } from './pages/terms-of-use';
import { NotFound } from './pages/not-found';
import { StaffWorkspace } from './staff/staff-workspace';
import { RoleManagement } from './admin/role-management';
import { AccountRoleForm } from './admin/account-role-form';
import { MyAccountPage } from './my-account/my-account';
import { AccountDeletion } from './my-account/account-deletion';
import { leaveGuard } from './reviews/leave-dialog';
import { ReportForm } from './reviews/report-form';
import { ReviewForm } from './reviews/review-form';
import { signedInGuard } from './account/signed-in-guard';
import { StadiumPage } from './stadiums/stadium-page';
import { stadiumResolver, stadiumTitle } from './stadiums/stadium-resolver';

export const routes: Routes = [
  { path: '', component: Home, title: 'Trouver un stade' },
  {
    path: 'stades/:slug',
    resolve: { lookup: stadiumResolver },
    children: [
      { path: '', component: StadiumPage, title: stadiumTitle },
      {
        path: 'avis',
        component: ReviewForm,
        title: 'Donner mon avis',
        canActivate: [signedInGuard],
        canDeactivate: [leaveGuard],
      },
      {
        path: 'avis/:reviewId/signalement',
        component: ReportForm,
        title: 'Signaler un avis',
        canActivate: [signedInGuard],
      },
    ],
  },
  { path: 'inscription', component: Register, title: 'Créer un compte' },
  { path: 'connexion', component: Login, title: 'Se connecter' },
  { path: 'verification', component: VerifyEmail, title: "Confirmation de l'adresse e-mail" },
  { path: 'nouveau-lien', component: ResendLink, title: 'Nouveau lien de confirmation' },
  { path: 'mon-compte', component: MyAccountPage, title: 'Mon compte' },
  { path: 'mon-compte/suppression', component: AccountDeletion, title: 'Supprimer mon compte' },
  { path: 'conditions-utilisation', component: TermsOfUse, title: "Conditions d'utilisation" },
  {
    path: 'moderation',
    component: StaffWorkspace,
    title: 'Espace modération',
    data: { space: 'moderation' },
  },
  {
    path: 'administration',
    component: StaffWorkspace,
    data: { space: 'administration' },
    children: [
      { path: '', component: RoleManagement, title: 'Administration' },
      { path: 'comptes/:id', component: AccountRoleForm, title: 'Rôle du compte' },
    ],
  },
  { path: '**', component: NotFound, title: 'Page introuvable' },
];
