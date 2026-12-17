# ADR 0011 — Account deletion by its holder, erased module by module

- Status: accepted
- Date: 2026-12-17
- Issue: #10

## Context

US04 lets any signed-in user delete their account and what they have posted, as the right to erasure of the GDPR
requires: no administrator step, no waiting time. The cadrage asks for a deletion in cascade (a review with its
ratings, costs and photos), the reports of the user anonymised, and the averages of the stadiums recomputed. In
v0.2.0 only the users module holds data on an account: reviews, photos, reports and drafts come with US07, US08,
US10 and US11. Modules talk through events only, and the boundary test of Spring Modulith runs in CI.

## Decision

- **The holder confirms with their current password**, compared as typed, on `POST /api/account/deletion`. Attempts
  share the slowdown of sign-in (ADR 0008), keyed by the address of the account and the client; a wrong password is
  answered with 400 `wrong-password`. No one-time code is asked: every member has a password, only the team receives
  codes. The maquette 1c, which asked for a code sent by e-mail, is adapted accordingly.
- **The users module deletes the account in one transaction**: the administrators are locked first, then the
  account (same order as ADR 0010). The last administrator is refused (409 `last-admin`) until another one is
  appointed, so that two administrators leaving at once cannot leave none. The database deletes the confirmation
  links and one-time codes of the account (`ON DELETE CASCADE`).
- **Each module erases its own data**, on the `AccountDeleted(accountId, deletedAt)` event published in the same
  transaction. The event carries no personal data: the account no longer exists when it is read. The issues of the
  modules still to come carry the matching criterion: reviews with their ratings, costs and photos deleted and
  averages recomputed (US07, #15), reports anonymised (US08, #17), moderation decisions kept without the account
  (US09, #18), photos removed from the object storage (US10, #19), drafts kept on the server deleted (US11, #21).
- **The e-mail to the former holder is a separate event**, `AccountDeletionEmailRequested(pseudo, email, deletedAt)`,
  listened to by the notifications module only and sent even above the daily ceiling of ADR 0007. The address would
  otherwise be copied in the `event_publication` table once per listening module. It stays in that table until the
  e-mail is sent (publications are deleted once completed).
- **The pseudo is held for 7 days** (`pseudo_reservation`, purged every night), so that nobody takes the name of a
  member who has just left; the address can register again at once.
- **The role log keeps its rows** with both references set to null (ADR 0010); they are kept with the application,
  without any personal data left.
- **The session of the request ends as on sign-out** (session invalidated, session and CSRF cookies deleted); the
  other sessions of the account end at their next request, through the filter of ADR 0010.
- **The application log** records the deletion at INFO and every refusal at WARN, with the account identifier and the
  client address only.

## Consequences

- **CA2 is only partly delivered in v0.2.0**, since reviews, photos and drafts do not exist yet; CA3 (reports
  anonymised) and CA5 (averages recomputed) are delivered by US08 and US07, whose recette runs REC-04-03 and
  REC-04-05.
- **Accepted risk: a publication that fails is not retried.** Spring Modulith keeps it in `event_publication`, with
  the address for the e-mail, but nothing republishes it yet: an unsent confirmation or an erasure missed by a
  module would stay until someone acts. Monitoring and purging these publications is added to T10 (#22).
- **Backups keep a deleted account until they expire.** After a restore, the accounts deleted since the backup are
  deleted again from the log lines `Account {id} deleted`; this procedure goes into the operations manual (T15).
- A deleted account cannot be restored, and the e-mail invites a holder who did not ask for the deletion to tell the
  board.

## Alternatives considered

- **One event with the pseudo and the address**: simpler, but every future listener would store personal data in
  `event_publication` for an account that no longer exists.
- **A deletion service of each module called by the users module**: synchronous and immediate, but it makes the
  users module depend on every other module, against the boundaries of the architecture.
- **Soft deletion (a flag on the account) and a later purge**: it keeps the personal data for a while for no use of
  the association, and every query would have to filter it out.
- **Keeping the reviews anonymously**, as the maquette 1c offered: ruled out by CA2 and by the cadrage, which delete
  them with the account.
