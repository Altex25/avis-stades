# ADR 0007 — Account registration: e-mail, passwords and abuse safeguards

- Status: accepted
- Date: 2026-12-07
- Issue: #7

## Context

US01 lets anyone create an account and prove that they control an e-mail address. The scoping requires OWASP Top
10:2025, the CNIL password recommendation of 2022, GDPR minimisation and data kept in France or the EU, on a small
budget. The application runs as a single instance on Clever Cloud. Registration sends e-mails, so it can be abused to
flood someone's mailbox or to exhaust the provider's daily quota, and its answers must not reveal which addresses
have an account. The choices below were reviewed by a security review, an accessibility review and a multi-angle
review of the decisions.

## Decision

- **E-mail provider: Brevo** (French company, data in the EU), through its SMTP relay, so no SDK is added
  (`spring-boot-starter-mail`). The free plan sends 300 e-mails a day. Messages are plain text and name the
  association in the sender and the subject: they carry no tracking pixel, and the first message received on recette
  is checked to confirm that its verification link is not rewritten into a Brevo redirection, which would expose the
  token to a third party.
- **Password hashing: bcrypt** through Spring Security's `DelegatingPasswordEncoder`. The `{bcrypt}` prefix stored
  with each hash allows a later change of algorithm without resetting accounts. Argon2id would need the BouncyCastle
  library; bcrypt is accepted by the CNIL and OWASP. Because bcrypt only reads 72 bytes and Spring Security refuses
  longer passwords, the policy caps passwords at 72 bytes in UTF-8, with a dedicated message.
- **Password policy** (CNIL 2022): 12 characters with four character classes, or 14 with upper case, lower case and
  digits. Both are examples of the CNIL deliberation 2022-100, which sets a minimum of about 80 bits of entropy. A
  third form, 20 characters with at least 8 different characters, was first accepted and then removed: it matched
  none of the CNIL examples and its entropy was not demonstrated. A passphrase remains possible if it follows one of
  the two forms. These composition rules and the 72-byte cap depart from OWASP ASVS (V6.2.5 and V6.2.9), which
  prefers length without composition rules: the CNIL recommendation is preferred, compensated by the rate limits
  and by the breached-password check required before production (#71).
- **No account enumeration**: an address that already has an account gets the same response as a new one. A verified
  owner receives an information e-mail; an unverified registration is restarted with the new details, so that an
  account created with someone else's address is only bound to a password once its owner confirms it. The requested
  pseudo becomes unavailable in every case: by the new account, or by a reservation kept 7 days.
- **Verification**: a 32-byte random token, stored as a SHA-256 hash, valid 24 hours, single use, replaced when a new
  link is sent. The page opened from the e-mail asks for the password of the registration, so that neither a mail
  scanner opening the link nor someone else who registered the same address in the meantime can bind it to a password
  its owner did not choose (#122, 26 December 2026; an explicit click was enough before). An owner who forgot the
  password registers again with the same address.
- **Abuse limits**, held in memory:
  - per client: 10 registrations and 10 link requests per hour, loose enough for supporters sharing one network;
  - per recipient: 3 e-mails per address per day, the key an attacker cannot forge. Beyond, the last link sent stays
    usable and the registration is left as it was (#122);
  - per account: 10 passwords per hour tried on a verification link;
  - overall: 250 e-mails per day, below the provider's quota; reaching it is logged.
- **Purge**: every night, registrations not confirmed within 7 days, used or expired tokens and expired pseudo
  reservations are deleted.

- **Sending**: e-mails leave after the commit, in the background and outside any transaction (`@Async` and
  `@TransactionalEventListener` instead of `@ApplicationModuleListener`), so that a slow provider does not hold the few
  database connections of the instance and stop the whole site (#122). Spring Modulith still records each publication
  until it succeeds.

## Consequences

- No new library beyond the Spring Boot mail starter; the limiter is a small tested class.
- The limits start empty after each restart or deployment, and would not be shared by several instances. This is
  acceptable for one instance; a shared store (database or Redis) would be needed to scale out.
- The per-client key is the client address. The check on recette showed that the Clever Cloud proxy appends to the
  `X-Forwarded-For` sent by the client, so Spring's `ForwardedHeaderFilter`, which takes the leftmost value, let a
  client choose its key (#73). The application now uses Tomcat's `RemoteIpValve`, which takes the rightmost address
  that is not a trusted proxy, i.e. the one appended by the Clever Cloud load balancer (ADR 0006). The per-recipient and overall limits do not depend on the client address.
- **Accepted residual risks**, to settle before production (#71):
  - the three e-mails a day are shared by the owner of an address and anyone who registers it: a stranger can still delay
    the registration of an address day after day, but no longer choose its password;
  - sending the same registration twice tells an address with a confirmed account (the reserved pseudo is refused the
    second time) from a new one;
  - a link is replaced even when the global ceiling of e-mails or a failure of the provider stops the new one.
- The terms of use are a provisional draft. Production requires the association to validate them, together with the
  GDPR information notice (article 13), the processing register entry and the data processing agreement with Brevo.
- The sender domain is the developer's for now; production must use a domain the association controls.
- These production prerequisites, with the open or invitation-only registration decision and the breached-password
  check, are tracked in issue #71, which blocks the production release.

## Alternatives considered

- **Mailjet**: equivalent French provider; Brevo was chosen for its larger free quota.
- **No e-mail in recette**: faster, but the verification could not be tested in real conditions.
- **Argon2id**: stronger memory-hard hashing, at the cost of an extra cryptographic library.
- **Bucket4j**: a complete rate-limiting library, useful for several instances, which the project does not have.
- **Invitation-only registration** for members of the association: a smaller threat model, but it would require the
  association's member list; left to the association to decide before production.
