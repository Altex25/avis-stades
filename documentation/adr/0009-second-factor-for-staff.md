# ADR 0009 — One-time code by e-mail for moderators and administrators

- Status: accepted
- Date: 2026-12-08
- Issue: #9

## Context

Moderators and administrators have wide rights: hiding reviews, and soon changing the roles of accounts (US15). The
scoping requires that their password alone is not enough to use them: a six-digit code sent by e-mail, valid five
minutes and usable once, confirms the session before any moderation or administration page or route. Supporters must
see no difference. Sign-in and sessions follow ADR 0008; Spring Security 7 already marks a password sign-in with the
`FACTOR_PASSWORD` authority and ships native multi-factor support. The volunteers are not technicians, which rules
out an authenticator application for now. The options were compared by a council of five independent reviews before
the choice.

## Decision

- **Native for the model and the access decision.** Accounts get a role (`MEMBER` by default, `MODERATOR`, `ADMIN`;
  an administrator also holds the moderator role). A confirmed session carries a typed `FactorGrantedAuthority`
  `FACTOR_OTT` next to `FACTOR_PASSWORD`. Only `/api/moderation/**` and `/api/admin/**` require both factors, through
  `AuthorizationManagerFactories.multiFactor()` combined with the role; the factory is not published as a bean, so the
  rest of the API is untouched. A team member without the code gets a 401 problem detail of type
  `second-factor-required` from `DelegatingMissingAuthorityAccessDeniedHandler`, never a redirect. The code is only
  asked of a holder of the role the route requires: a member on either space, or a moderator on the administration,
  gets 403 and is never invited to give a code; an anonymous caller keeps the 403 of ADR 0008.
- **Two JSON routes of the application for the code**, on the pattern of the sign-in of ADR 0008:
  - `POST /api/session/code` (signed in, CSRF): refused to members; otherwise previous unused codes of the account are
    voided, a new one is stored, its identifier kept in the HTTP session, and the e-mail is sent after the transaction
    commits. A new code is refused within 60 seconds of the previous one, beyond five in an hour, and for a day
    after three codes used up by wrong attempts (429 with `Retry-After`, and a warning in the log). Without that
    lock, five attempts on each of five codes an hour would leave about one chance in five a year to guess a code;
    with it, at most fifteen attempts a day remain;
  - `POST /api/session/code/verification` (signed in, CSRF): the attempt is counted first, by one conditional SQL
    update (code of this session and this account, not used, not expired, fewer than five attempts) that keeps the
    row locked until the end of the check; only then is the HMAC compared and the code consumed. Requests sent at
    the same moment are therefore compared one at a time, never more than five per code. On success the authentication is rebuilt with the same principal and the
    factor added, then the session identifier and the CSRF token are renewed, as at sign-in.
- **Codes are never stored in clear**: the database keeps an HMAC-SHA256 under a server key (`ONE_TIME_CODE_KEY`,
  at least 32 characters), so a copy of the database does not reveal valid codes. Only the local profile and the
  tests hold a fixed key; any other profile without the variable refuses to start.
  Codes are drawn with `SecureRandom`, purged one day after expiry, and deleted with their account.
- **The log** records codes sent, accepted and refused with the reason (wrong, expired, used, exhausted, no code),
  and access refused for a missing factor, with the account identifier and, for refusals, the client address. It
  never holds a code or an e-mail address.
- **The second factor lasts as long as the session** (one hour without activity, ADR 0008); there is no separate
  validity for it and no "remember this device".

## Consequences

- **Accepted residual risks**:
  - the code and the future password reset (US14) reach the same mailbox: whoever controls the mailbox of a team
    member can take over the account. US14 must at least warn the team member and void the confirmed sessions;
  - the role is read at sign-in: a role withdrawn stays active in sessions already open until they end. US15 must end
    the sessions of an account whose role changes. US15 chose instead to read the role again on every request and
    to ask for a new code after any change of role (ADR 0010);
  - the code travels in clear in the `event_publication` table between the commit and the sending of the e-mail, as
    the confirmation links of US01 do; the row is deleted once the e-mail is sent;
  - two code requests sent at the same instant by one account could both pass the delay check. No longer accepted since
    26 December 2026 (#122): the account is locked while a code is issued, so only one code leaves.
- Code e-mails count towards the daily e-mail ceiling of ADR 0007 but are always sent: anyone can trigger the other
  e-mails, and reaching the ceiling must not lock the team out of moderation. They are already bounded per account
  (five an hour, a day's lock after repeated failures), and the team is small.
- The first administrator is designated once by the operator with an SQL update documented in the README; US15 then
  lets administrators assign roles from the application (ADR 0010).
- The PWA counts the five minutes from the moment the code is received, so that a wrong device clock cannot shorten
  them; the server remains the authority on expiry.
- A later story using Spring Security's own sign-in filters (passkeys, for example) will have to add
  `@EnableMultiFactorAuthentication`, which only adapts those filters.

## Alternatives considered

- **Spring Security's one-time token login (`oneTimeTokenLogin`)**: it opens a session from a token found by its
  value alone, a passwordless sign-in. Strengthening an existing session would have meant replacing its token
  service, its format, its handlers and its link to the account: only the name would have remained.
- **An authenticator application (TOTP)**: stronger against a compromised mailbox and without e-mail delays, but the
  issue asks for a code by e-mail and the volunteers would need to install and keep an application; it can be offered
  later as an option.
- **Storing a hash of the code without a key**: six digits make one million possibilities; anyone with a copy of the
  database could find the code of a pending row at once.
