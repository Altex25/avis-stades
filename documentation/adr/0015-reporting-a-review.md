# ADR 0015 — Reporting a review

- Status: accepted
- Date: 2026-12-25
- Issue: #17

## Context

Reviews are published without being read first (ADR 0014). Members need a way to point out a fake, offensive or off-topic one,
and article 16 of the Digital Services Act asks every hosting provider, whatever its size, for an electronic notice
mechanism. US09 brings the queue where moderators decide.

## Decision

- **A page of its own**, reached from each review except one's own, recalls the review above the form. A visitor signs in
  first and comes back to it. One's own review is recognised by the pseudo; the server decides in any case.
- **Five reasons**: fake, offensive, off-topic, personal data, other. Details are optional, mandatory for « other ».
- **One report per review and per account**, enforced by a unique constraint and `ON CONFLICT DO NOTHING`. A repeated request is
  told « already reported », which is true, so no identifier has to come from the browser. Ten attempts per account per hour.
- **The reporter is never told to anyone but the moderation module.** No answer of the API names them; logs give the report, not
  the account, and never what was written. A hidden, erased or unknown review gets the same 404.
- **The review stays visible** until a moderator decides, whatever the number of reports.
- **Each report is acknowledged by e-mail**, as article 16 (4) asks when the address is known. `ReviewReported` carries
  neither the address nor the identifier of the report; `notifications` asks `users` for the address when it sends, so that no address is copied into the event
  table. The e-mail quotes neither the review nor the details.
- **Acknowledgements use at most half of the daily ceiling of e-mails**, so that a flood of reports cannot keep registrations from
  being confirmed. The report is saved in any case.
- **Deleted accounts and erased reviews.** On `AccountDeleted`, the reports of the account stay without any link to it. On
  `ReviewDeleted`, the reports of the review are erased: nothing is left to moderate. Both are caught up at startup and each night,
  as in ADR 0014; if accounts or reviews cannot be read, nothing changes.
- `moderation` depends on `reviews` and `users`, `notifications` on `moderation`, never the other way round.

## Consequences

- Reports are saved but nobody sees them until US09: both are to be opened to members together.
- Reporting needs an account, while article 16 speaks of any individual. A contact address in the terms of use will cover the
  others; it is a prerequisite of production (#71).
- Article 16 (5) also asks to tell the reporter the decision and the possible redress: to be done with US09.
- Details written by a reporter are kept as they are after the account is deleted. The page asks not to put personal data there,
  and the pages and the e-mail about the deletion of an account say that reports are kept.
- An acknowledgement that could not be sent stays in the event table with the account and the exact time of the report, even after
  the account is deleted: purging failed publications is up to the monitoring ticket (#22), as in ADR 0011.
- When half of the ceiling is reached, the page still announces an e-mail that will not come.
- Moderators are not alerted by e-mail.

## Alternatives considered

- **A form under the review or in a dialog**: harder to come back to after signing in, and cramped on a phone.
- **Hiding a review automatically after several reports**: an easy way to silence someone.
