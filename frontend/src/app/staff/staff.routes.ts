import { Routes } from '@angular/router';
import { AccountRoleForm } from '../admin/account-role-form';
import { ReviewRemoval } from '../admin/review-removal';
import { RoleManagement } from '../admin/role-management';
import { StadiumEditor } from '../admin/stadium-editor';
import { StadiumList } from '../admin/stadium-list';
import { ModeratedReview } from '../moderation/moderated-review';
import { ModerationJournal } from '../moderation/moderation-journal';
import { ModerationQueue } from '../moderation/moderation-queue';
import { leaveGuard } from '../shell/leave-guard';
import { StaffWorkspace } from './staff-workspace';

/** Pages of the moderators, loaded only when one of them is opened: most users never need them. */
export const moderationRoutes: Routes = [
  {
    path: '',
    component: StaffWorkspace,
    data: { space: 'moderation' },
    children: [
      { path: '', component: ModerationQueue, title: 'Espace modération' },
      { path: 'traites', component: ModerationJournal, title: 'Avis traités' },
      { path: 'avis/:reviewId', component: ModeratedReview, title: 'Avis signalé' },
    ],
  },
];

/** Pages of the administrators, loaded on demand too. */
export const administrationRoutes: Routes = [
  {
    path: '',
    component: StaffWorkspace,
    data: { space: 'administration' },
    children: [
      { path: '', component: RoleManagement, title: 'Administration' },
      { path: 'comptes/:id', component: AccountRoleForm, title: 'Rôle du compte' },
      {
        path: 'avis/:reviewId/suppression',
        component: ReviewRemoval,
        title: 'Supprimer un avis',
        canDeactivate: [leaveGuard],
      },
      { path: 'stades', component: StadiumList, title: 'Stades' },
      {
        path: 'stades/:slug',
        component: StadiumEditor,
        title: 'Modifier un stade',
        canDeactivate: [leaveGuard],
      },
    ],
  },
];
