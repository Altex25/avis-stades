# ADR 0013 — Reviews, and averages computed in advance

- Status: accepted
- Date: 2026-12-25
- Issue: #14 (third item of #16)

## Context

US06 shows the ratings, the average cost of a trip and the reviews of a stadium. No review exists yet: the form comes with
US07. US06 therefore lays the foundations that US07, US08 (reports), US09 (moderation) and US12 (own reviews) will build on.
The scoping documents ask for averages computed in advance by the statistics module, updated by events, and for a stadium
page displayed in less than 2 s on 4G.

## Decision

- **A review belongs to the `reviews` module**: a stadium, an author, a day of visit, a date of publication, a status
  (`PUBLISHED` or `HIDDEN`), ratings and costs in their own tables, an optional comment. The database refuses a second
  review of the same stadium by the same author for the same day.
- **The author is an identifier without foreign key.** Deleting an account goes through `AccountDeleted` (ADR 0011), which
  US07 will listen to. The API gives the pseudo and nothing else about the author; an unknown author reads « Compte
  supprimé ». Pseudos come from `AccountPseudos`, the public interface of `users`.
- **Six criteria**, those of the scoping documents: atmosphere, catering, access, comfort, value for money and
  accessibility for people with reduced mobility. The last one may be left out: someone who does not know should not have to
  give a rating that others would rely on. The page always says how many reviews give it.
- **Averages cover published reviews only, whatever their date.** The average of a criterion covers the reviews that rate
  it; the rating of a review is the average of its rated criteria, and the rating of a stadium the average of its reviews.
  For costs, an item left empty counts as 0 €, so that items add up to the total; a review without any cost is left out.
  Values are stored with ten decimals and rounded once, in the answer.
- **A stadium is always computed as a whole**, from its reviews, when `ReviewPublished` or `ReviewHidden` is received. A
  repeated event changes nothing. An advisory lock on the stadium is taken before the reviews are read, so that two
  simultaneous events cannot leave outdated averages.
- **Every stadium is computed again at startup, in the background, and each night**, because an event whose handling failed
  is not sent again (ADR 0011). The recette instance is off at night: startup is what matters there.
- **Both modules read their tables with `JdbcClient`**, as the catalogue does (ADR 0012).
- **Fictitious reviews are loaded only where they are asked for.** `db/demo` is outside the default Flyway locations; the
  `recette` and `local` profiles and the smoke test add it, and a test refuses it in any other configuration file. Each one
  is marked in the database and on the page. Their four accounts have an address in `.invalid` and a password hash that no
  password can match.
- **Responses are compressed by the application.** Without it, the stadium page took 3.0 s to appear on slow 4G. An
  attack on compressed responses (BREACH) needs a secret and a text chosen by the attacker in the same body: the CSRF token
  is only in a cookie and a header, `/api/session` and `/api/account` repeat nothing from the request, and the session
  cookie is `SameSite=Lax`. A response that holds private data must never repeat what was sent.

## Consequences

- After a lost event, averages stay wrong until the next startup or the next night.
- Every amount is in euros, including for trips to England. The scoping documents planned a currency for each amount.
- Rounded items may not add up exactly to the rounded total; the page says that amounts are rounded.
- Pages are counted from the newest review. If a review is hidden between two pages, the next page skips one:
  accepted (ADR 0016).
- Erasing the reviews of a deleted account (US07) needs its own nightly catch-up, for the same reason as the averages.
- Smoke tests that read the fictitious reviews are tagged `@demo`: to be excluded in production.
- Members publish reviews since US07 (ADR 0014). Moderators hide and restore them since US09 (ADR 0016).
- `R__demo_reviews.sql` cannot simply be removed from a database that has received it: Flyway would refuse to start. To
  drop the fictitious reviews, keep the file and leave only its `DELETE` statements.
- Speed is measured by hand with `frontend/e2e/stadium-page-speed.mjs`, not in the CI, whose speed varies too much:
  1.5 s and 142 kB on 25 December 2026, on the packaged application on a developer's computer (slow 4G simulated at
  1.6 Mbit/s and 150 ms, empty cache). The recette instance remains to be measured.

## Alternatives considered

- **Adjusting averages by the difference of each review**: faster, but a lost or repeated event would distort them for good.
- **Computing averages at each read**: always right, but contrary to the requirement, and slower as reviews accumulate.
- **Making the accessibility rating mandatory**, as #15 first asked: guesses would mislead those who depend on it.
