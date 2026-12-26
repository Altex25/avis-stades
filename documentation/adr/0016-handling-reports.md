# ADR 0016 — Handling reports

- Status: accepted
- Date: 2026-12-25
- Issue: #18

## Context

Members report reviews (ADR 0015). Volunteer moderators, not technicians, have to decide within 48 hours, without arbitrariness.
Articles 16 and 17 of the Digital Services Act ask to tell the reporter the outcome, and the author the rule broken, the
reasons, whether automated means were used and how to contest.

## Decision

- **A list, then a page per review**, as in the administration. The queue groups the open reports by review, from the oldest
  first report. The page shows the review, the reasons with what members wrote, and the earlier decisions.
- **Three decisions**: keep (in one click), hide (a ground and a statement are mandatory), restore a hidden review (a statement is
  mandatory). A decision is never changed: another one is taken. All of them make the journal.
- **A decision only counts if nothing has changed.** It is sent with the latest decision and the number of open reports that the
  page showed. If either differs, everything is rolled back and the page is read again. The number alone would not do: a colleague
  may have closed one report and another may have arrived since. Between two decisions, reports can only add up, so the number is
  then enough.
- **The review is locked while a decision or a report is saved**, so that a report never lands on a review being hidden: it would
  stay in the queue with nothing left to decide.
- **Nobody decides about their own review**, and moderators are never told who reported. On their own review, they see the reasons
  but not what members wrote, which could tell who they are.
- **`moderation` decides, `reviews` hides or restores** through `ReviewModeration`, in the same transaction, and announces
  `ReviewHidden` or `ReviewPublished`, so that the averages follow. An event the other way would have made the modules depend on
  each other and left the review visible for a moment.
- **E-mails** are sent on `ReviewModerated`, which carries the identifier of the decision only: addresses and statement are read when
  they are sent. The author is told of a hidden or restored review whatever the daily ceiling; reporters are told the outcome, not
  the statement. Authors and reporters are handled separately, and one unreachable reporter does not stop the others.
- **Every morning at 8, Paris time**, moderators and administrators are reminded of what waits, if anything does.
- **Nothing is sent to `.invalid` addresses**, which belong to the accounts of the demo reviews.
- **Deleted accounts and erased reviews.** The decisions of a deleted moderator stay without their name. Those about an erased review
  stay without their statement, which is about its author. Both are caught up at startup and each night.
- **Administrators can delete any review for good** (US20, #124, 26 December 2026), reported or not, from their own space
  (`/api/admin/reviews`). It is a decision like the others, `DELETED`, that the route of the moderators refuses: moderators hide,
  which can be undone. A ground and an explanation are required.
  - The journal keeps the date, the stadium, the ground and the administrator. It never gets the explanation, which is about the
    author of a review that no longer exists: it only leaves in the e-mail to the author, who is advised to keep it.
  - `ReviewRemoved` therefore carries what the author is told, since the review no longer exists when the e-mail is sent. Those who
    reported are told through another event, `ReportedReviewRemoved`, so that they are never stored next to the author.
  - **Accepted risk**: both events stay in `event_publication` until the e-mail is sent. If it fails, the explanation stays there and
    the author is not told, although the page says so: nothing sends an event again yet (ADR 0011, #22).
  - Administrators delete their own reviews from « Mes avis », like any author (ADR 0014).
- **The pages of the team are loaded on demand**: they weighed on everyone's first visit.

## Consequences

- The author is asked to write to the association to contest, but no address can be given yet (#71). It is needed before opening.
- Reporters are not told when a review they reported is restored.
- A member cannot report the same review again after a decision; another member can, and the review comes back to the queue.
- A moderator can only hide a review that someone has reported. They may have reported it themselves: the association has few
  volunteers, and the journal shows who decided.
- The queue is split by position: a review handled by a colleague between two pages makes the next page skip one, which comes back
  when the list is opened again. The same holds for the public list when a review is hidden (ADR 0013). Accepted, as both are rare
  and nothing is lost.
- Deleting frees the visit: the author may publish about it again at once, while a hidden review prevents it. Against someone who
  insists, hiding protects better.
- After a backup is restored, the reviews deleted since come back: delete them again from the lines `Decision … about review …:
  DELETED` of the log.
- If the author of a deleted review contests, the association has to ask for the e-mail: nothing else holds the explanation.
- No retention period is set yet for the journal (#27).
- Replaying the script of the demo reviews publishes again a demo review that was hidden.
- The recette instance is off at night: the reminder leaves only when it is on at 8.
- An e-mail that could not be sent is logged and not sent again (ADR 0011). The mail server has 5 seconds to accept the connection
  and 10 to answer, so that it cannot hold the application.

## Alternatives considered

- **A split view or one card at a time**: harder to use with a keyboard, or without an overview.
- **Asking for a correction**, as the mockup shows: a published review cannot be edited (ADR 0014).
- **Locking a review while a moderator reads it**: a forgotten page would block the others.
