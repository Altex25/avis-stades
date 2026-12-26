# ADR 0018 — Stadium photos

- Status: accepted
- Date: 2026-12-26
- Issue: #120

## Context

The page of a stadium opens on a text. Administrators want to show the stadium itself, across the page and behind its name, for the
99 stadiums already in the catalogue. Photos of reviews stay within their review (ADR 0017). Most photos will come from other people,
often under a Creative Commons licence, which asks to name the author.

## Decision

- **One photo for each stadium, chosen by an administrator** from the administration, whose one-time code is confirmed (ADR 0009).
  Administrators also find a link on the page of each stadium.
- **The `photos` module learns a second format**: a banner is wider than it is high and at least 1200 pixels wide. It is kept at
  1600 and 800 pixels. Everything else is unchanged: conversion, storage, erasure.
- **The photo is decorative.** The heading names the stadium. A veil keeps white text at a contrast of 4.5 at least on a white photo, and a
  dark background does so while the photo loads or when it fails.
- **Phones get the small version** through a `media` condition: a list of widths would let their dense screens choose the large one.
- **No photo without a credit.** The author and the licence are required, and the source too for the public domain and Creative
  Commons. The page shows them with links, and says that a Creative Commons photo is cropped.
- **Licences that forbid changes or commercial uses are not offered**: the banner crops the photo, and the second notion is too vague.
- **Three framings**, top, middle and bottom, rather than a free crop: enough to keep the stands in view.
- **Both addresses are signed for an hour**, as the photo is public.
- **Every change is logged** with its author and date. The author has no foreign key; deleted accounts are forgotten on
  `AccountDeleted`, and each night for what was missed (ADR 0011).
- **One photo is received at a time**, and another one is refused at once: the server has little memory.

## Consequences

- `stadiums` now writes to the database, still without a JPA entity, and depends on `photos` and `users`.
- When two administrators change the same photo, the last one wins; both changes are in the log.
- **The application does not check rights.** In French law, the exception for photos of buildings (article L122-5, 11° of the intellectual
  property code) is for natural persons and excludes commercial uses: a photo of a recent stadium may need the agreement of its
  architect. This is to be settled by the association before the opening to the public.
- The name of the author stays public as long as the photo does.
- The ratings are visible in 1.5 s on a simulated slow 4G, for 240 kB, with a detailed photo of 92 kB (`stadium-page-speed.mjs`,
  26 December 2026, on a developer's computer). The photo may arrive after them.
- When the transaction fails after the new file is stored, the former photo stays and the new file is left to the nightly cleanup, as in
  ADR 0017: the outcome of the transaction may be unknown.
- Without storage, a photo cannot be saved, and pages that have one show their dark background.

## Alternatives considered

- **Photos taken from the reviews**: no work for administrators, but nothing for stadiums without review, and a moderated photo would
  disappear from the top of the page.
- **Editing on the page of the stadium itself**: no view of the stadiums without photo, and more code for every visitor.
- **A free text for the credit**: easier to type, and easier to leave incomplete.
