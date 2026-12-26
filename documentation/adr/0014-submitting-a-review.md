# ADR 0014 — Submitting a review

- Status: accepted
- Date: 2026-12-25
- Issue: #15

## Context

US07 lets a member review a stadium they visited: date, expenses, ratings, means of transport, departure city and comment.
It is the first time the application writes a review, and the feature shown to the certification jury. Supporters fill it in
on a phone, often with a poor connection: an answer may be lost, and an entry must not be. US11 will add drafts and offline
submission. The tables and the averages exist since ADR 0013.

## Decision

- **A form in five steps** (visit, expenses, ratings, comment, summary), as in the mockup. The step is part of the address, so
  that the back button returns to the previous one. A step opens only when those before it are valid. Leaving with an entry
  asks for a confirmation.
- **The browser creates the identifier of the review**, once, and sends the same one at each attempt. The database decides,
  with its primary key and `ON CONFLICT DO NOTHING`: a repeated request gets 200 and the review already saved, a new one 201.
  The identifier of another author's review gets 409 and nothing else. US11 will reuse this.
- **The rules live in a class without framework** (`NewReview`), which reports every invalid field at once with a stable code.
  The form applies the same rules and shows the same messages. Both take the current day in Paris.
- **A review is published at once**, and moderated afterwards if someone reports it (US08, US09).
- **The author is the account of the session**, never a value of the request.
- **The departure city is private.** It is saved with the review, never given by the API nor logged, and erased with it. It is
  optional; its purpose, estimating the carbon footprint of trips, is stated next to the field and in the terms of use.
- **Limits**: ten reviews per account per hour, 10,000 € per expense item, visits since 1 January 2000, comments of 2,000
  characters. The limit per hour uses the in-memory counter of ADR 0007, moved to the root package so that every module can
  use it.
- **An expired session does not lose the entry.** The author signs in again in another tab, then tries again. A visitor who
  asks for the form signs in first and comes back to it; the return address only accepts a path of the application.
- **Reviews disappear with the account.** `reviews` listens to `AccountDeleted`, erases the reviews of the account, hidden ones
  included, and publishes `ReviewDeleted`, which makes `statistics` compute the stadium again. As an event whose handling
  failed is not sent again (ADR 0011), reviews without account are also erased at startup, before the application reports that
  it is ready, and each night. If accounts cannot be read, nothing is erased.
- **The page of a list of reviews is read in one transaction** (`REPEATABLE READ`): a review erased between two reads no longer
  breaks it.

## Consequences

- Photos are sent with the review since US10 (ADR 0017).
- An author cannot correct a published review; the summary says so.
- Since US12 (#20, 26 December 2026), an author can delete any of their reviews, reported or hidden ones included, from « Mes avis »,
  and write another one about the same visit: a person may erase what they wrote. The reports and the statement about it are erased
  too (ADR 0016). The review of someone else is answered like an unknown one.
- « Mes avis » asks for what follows the reviews already shown, not for a page number: a deletion would make a page skip a review. The
  reason of a hidden review comes from `moderation` through `HidingReasons`, an interface of `reviews`, so that the modules keep
  depending on each other one way only.
- **Accepted risk**: a submission sent again after its review was deleted publishes it again. It takes a lost answer, then a deletion
  from another page, then a retry from the first one. The identifier of a deleted review is free again, for any account: a past
  decision of the journal could then point to the new review. Nothing about the former author is revealed.
- When an author deletes a reported review, the members who reported it are not told: there is nothing left to examine, and the
  answer would reveal nothing more than the page of the stadium does.
- After a backup is restored, the reviews that their authors deleted since come back, like deleted accounts (ADR 0011): delete them
  again from the lines `Review … deleted by its author …` of the log.
- A review deleted from another tab can still make the list skip one until the page is read again.
- The counter restarts with the application and counts per instance.
- Averages are computed right after the publication: the page of the stadium reads them once more two seconds later.
- Reloading the page of the form loses the entry until US11; the browser warns first.
- Creating an account does not lead back to the form, because the address has to be confirmed first.
- The session is read again before each submission: if another account has signed in from another tab, the page says so
  and waits for a second confirmation, since a published review cannot be corrected.
- The scoping documents planned drafts on the server (`BROUILLON` status). US11 will keep them on the device instead.

## Alternatives considered

- **One long page or an accordion**: long on a phone, with errors that may hide in a folded section.
- **One question per screen**: about twelve screens for the same answers.
- **A separate idempotency key**: one more table for the same result.
- **Review before publication**, as the mockup says: contrary to the scoping documents, and too much work for volunteers.
