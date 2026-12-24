# ADR 0008 — Sign-in, sessions and slowing down password guessing

- Status: accepted
- Date: 2026-12-08
- Issue: #8

## Context

US02 lets a supporter sign in with their e-mail address and password, and sign out. The scoping requires sessions
kept in an HttpOnly cookie with CSRF protection, a generic message when the credentials are wrong, a progressive
slowdown after five failures on the same account, and a log of sign-ins without passwords or other sensitive data
(OWASP A07 and A09). Accounts whose address is not confirmed must not be able to publish (US01, ADR 0007). The
application runs as one instance, and two-factor authentication for moderators and administrators follows in US03.
The options below were compared by a council of five independent reviews before the choice.

## Decision

- **A dedicated sign-in endpoint that speaks JSON**, like the rest of the API: the page sends the address and the
  password to `POST /api/session`. The checks themselves are Spring Security's own building blocks, assembled as its
  documentation describes ("storing the authentication manually"): bcrypt password check, then a new session
  identifier, then a new CSRF token, then the signed-in state saved in the session. Signing out
  (`POST /api/session/logout`) is Spring Security's standard sign-out: the session is destroyed on the server and its
  cookie deleted, along with the CSRF cookie; the page then reads the session again, which brings a new CSRF token for
  the next sign-in.
- **One form of the address everywhere**: registration, sign-in and the slowdown all compare the address without
  surrounding spaces and in lower case, and the database lookup uses the same lower-case index as the uniqueness rule.
  A case-insensitive comparison in SQL (`upper()`) was rejected because it folds look-alike letters (the dotless `ı`,
  the long `ſ`) onto plain ones: a variant of an address would have opened the account while escaping the slowdown
  counted for that address.
- **Nothing is revealed to someone who does not know the password.** A wrong password and an unknown address get the
  same answer, in about the same time. An unconfirmed account is only told to confirm its address once the right
  password has been given; it then gets no session at all, so it cannot publish.
- **The session cookie** is HttpOnly (unreadable by scripts), Secure behind the TLS proxy, `SameSite=Lax`, and expires
  after one hour without activity. There is no "remember me".
- **Slowing down password guessing**, on three levels, without ever making the server wait:
  - for one address typed from one connection: the first five failures are free, then each new failure imposes a wait
    before the next attempt, 30 seconds and doubling each time, up to 15 minutes. A successful sign-in resets it;
  - for one address from any connection: after 20 failures in an hour, every attempt waits until the hour frees up.
    This keeps the "five failures on the same account" rule effective against someone changing connection, while one
    person typing a moderator's address from one connection cannot lock them out for long;
  - for one connection on any addresses: after 100 failures in a quarter of an hour, every attempt from it waits until
    the quarter frees up. This stops one machine from trying a common password on many addresses, while leaving room
    for the many supporters who share one public address in a stadium or behind a mobile operator;
  - a connection is its IP address, or its /64 network for IPv6, since one subscriber usually holds a whole /64 and
    could otherwise change address at each attempt;
  - every attempt is counted as a failure before its password is checked, in one indivisible step, and given back once
    the password is proved: attempts sent at the same moment cannot slip past the limits;
  - the page shows "Trop de tentatives. Réessayez dans N secondes / minutes"; the API answers 429 with `Retry-After`;
  - addresses are counted whether or not they have an account, so the slowdown reveals nothing either.
- **The log** records successful sign-ins and sign-outs with the account identifier, and failures and slowdowns with
  the first 12 characters of a SHA-256 fingerprint of the address and the client address. It never holds a password or
  an e-mail address. The fingerprint is pseudonymised data, not anonymous data: whoever already knows an address can
  compute it and find that address in the log, so the log keeps the protection and retention of personal data.

## Consequences

- Sessions and slowdown counters live in the memory of the single instance: **each deployment signs everybody out**
  and resets the counters. With about 1,200 members and rare deployments this is accepted; an offline draft (US11) is
  kept on the device and sent again after signing back in. Several instances would require a shared store (Spring
  Session JDBC), which the scoping already plans for that case.
- The counters are bounded (10,000 keys per level, entries forgotten after a day at most) so that a flood of random
  addresses cannot exhaust the 512 MiB instance; when the bound is reached, keys not slowed down yet are dropped first,
  so that a flood cannot erase the slowdown of an address under attack.
- **Accepted residual risk**: someone using four or more connections can keep a given address at its 20 failures an
  hour, so that its owner waits up to an hour before each new attempt, even with the right password. Telling the owner
  apart would need a cookie remembering a device that already signed in, or a challenge after the limit; both are left
  to the security hardening ticket (T11), and an administrator can still restart the instance to clear the counters.
- Spring Security marks a password sign-in with the `FACTOR_PASSWORD` authority; US03 adds the one-time code factor
  and requires both on moderation and administration routes (ADR 0009). Since US15, the account stored in the
  session is brought up to date with the database on every API request, so that a change of role or a deleted
  account counts from the next request (ADR 0010).
- Resetting a forgotten password is not covered by any story yet: US14 (#83) was created; the sign-in page shows no
  "forgotten password" link until then.

## Alternatives considered

- **Spring Security's form login**: it would have required the page to send a form instead of JSON, and custom JSON
  handlers and a slowdown filter anyway.
- **A custom JSON authentication filter**: no gain over the documented controller pattern, which is also compatible
  with the multi-factor support of US03.
- **Sessions stored in the database (Spring Session JDBC)**: they would survive deployments and allow a list of signed
  in devices, at the cost of a dependency and a table; not needed with one instance.
- **Counting failures per address only**: simpler, but anyone could keep a moderator locked out by typing their
  address; **per connection only**: someone changing connection could guess without limit.
