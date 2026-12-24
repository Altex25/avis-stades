# ADR 0010 — Account roles managed from the application, read again on every request

- Status: accepted
- Date: 2026-12-10
- Issue: #85

## Context

US15 lets an administrator give or withdraw the moderator and administrator roles from the application, instead of
the SQL update of ADR 0009. A change must apply from the next request of the account, the last administrator must
never be removed, every change must be logged and its holder told by e-mail. Until now the role was read at sign-in
and kept in the session (ADR 0008): a role withdrawn stayed active in sessions already open, which ADR 0009 left to
US15. Sessions are held in memory by a single instance (ADR 0008). The options were compared by a council of five
independent reviews before the choice.

## Decision

- **The database is the reference for the role.** A filter of the users module, placed in the security chain before
  the authorisation rules, reads the account again by its identifier on every `/api/**` request of a signed-in
  session, recognised by the same path matching as those rules so that an encoded path cannot skip it (static files
  of the PWA are not concerned):
  - a deleted or unverified account loses its session, and the request goes on as a visitor's;
  - otherwise the principal and its roles are rebuilt from the stored account; the password factor is kept, and the
    one-time-code factor only if the code was confirmed strictly after the last change of role
    (`user_account.role_changed_at`, empty until the first change), and codes sent but not used yet expire with the
    change. Whoever gains a role, or loses then regains one in the same session, gives a new code before using it;
  - the session is saved again only when something changed; a request that saved an outdated context is corrected
    by the next one;
  - a failure to read the account fails the request: the session is never trusted instead of the database.
- **A change of role is one transaction**: the administrators are locked first (`SELECT … FOR UPDATE`, in the order
  of their identifiers), then the account. Removing the role of the last administrator is refused (409
  `last-admin`), even when administrators demote themselves, so that two administrators demoting each other at the
  same moment cannot both succeed. The new role and its date are stored, a row is added to the `role_change` log
  (author, account, previous and new role, date), and an `AccountRoleChanged` event is published. Asking for the
  current role changes nothing; unknown and unverified accounts are refused (404 `account-not-found`, 409
  `account-not-verified`).
- **The log keeps its rows when an account is deleted**: both references are set to null, and the administration
  shows « compte supprimé ». They are kept with the application, without any personal data left (ADR 0011).
- **Reads are under `/api/admin/**`**, so they require the administrator role and both factors (ADR 0009): search
  by exact address (case ignored) or by the start of a pseudo (20 results at most), one account, the team, and the
  latest ten changes. Only verified accounts are shown, always with a masked address.
- **The application log** records every change at INFO (identifiers of both accounts, roles, client address) and a
  refusal for the last administrator at WARN, never an e-mail address.
- **The holder of the account is told by e-mail** once the transaction has committed, even above the daily ceiling
  of ADR 0007: the message gives the new role, its rights and, for a team role, the one-time code to expect. It does
  not name the administrator; it invites the holder to tell the board if the change is unexpected.

## Consequences

- **Measured cost**: one read of an account by its primary key per API request. On the local stack, over 200
  `GET /api/session` of a signed-in session after a warm-up, the median went from 0.95 ms to 1.70 ms and the 95th
  percentile from 1.61 ms to 2.01 ms. The recette database is reached over the network, so the difference there is
  of the order of one round trip.
- **The database becomes necessary for every signed-in API request**: if it is down, those requests fail instead of
  being served from the session. Visitors and the PWA files are not affected.
- **Requests already running when a role changes finish with the old role**; the next one applies the new role.
- **Accepted risk**: a compromised administrator account can appoint other administrators. It is limited by the
  second factor of ADR 0009, the log, and the e-mail to each holder.
- The first administrator is still designated once per environment by the SQL update of the README, which now also
  sets `role_changed_at`.
- US04 and US14 (password reset) will reuse the same filter: deleting an account already ends its sessions at their
  next request.

## Alternatives considered

- **Ending the sessions of the account through a session registry** (`SessionRegistry`, or Spring Session's
  `FindByIndexNameSessionRepository`): it signs the holder out instead of updating the rights, depends on how and
  where sessions are stored, and leaves a window between the change and the end of the sessions.
- **A list in memory of the accounts whose role changed**: cheaper per request, but lost at each restart and wrong
  as soon as a second instance runs.
- **Keeping the role read at sign-in**: simplest, but a withdrawn role would stay active for up to an hour of
  activity, which CA2 rules out.
