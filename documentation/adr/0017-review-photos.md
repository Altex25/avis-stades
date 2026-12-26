# ADR 0017 — Review photos

- Status: accepted
- Date: 2026-12-26
- Issue: #19

## Context

Members add up to three photos to a review, mostly from a phone. A phone writes the place in each file, and its photos are too
heavy for the 512 MiB of the recette instance: opening one of 48 megapixels took 340 MiB in a trial. Java cannot write WebP.

## Decision

- **The browser reduces each photo** to 1600 pixels at most and draws it again as a JPEG, upright. The position never leaves the
  phone, and little is sent.
- **The server trusts none of it.** It only accepts a JPEG by its signature, 2 MB and 1600 pixels per side at most, read in the
  header before anything is decoded. It converts it with `cwebp -metadata none` into two WebP files, 400 and 1600 pixels, one photo
  at a time and ten seconds at most.
- **`cwebp` 1.6.0, published by Google, is shipped in the jar** for Linux x64, as one file without dependency; its digest is checked by
  a test. Elsewhere the one of the system is used. If it does not run, the application starts and only photos are refused.
- **A seventh module, `photos`**, converts, stores, signs and erases. It knows nothing about reviews, so that the photos of the
  stadiums use it too (ADR 0018). The scoping documents had put photos within reviews.
- **Files are kept in a private S3 bucket**, under random names: Garage locally (ADR 0003), Cellar on Clever Cloud. The AWS SDK signs the
  addresses, which is easy to get wrong by hand; its Netty and Apache clients are left out to save memory.
- **Signed addresses**: an hour for thumbnails, given with the reviews. A whole photo goes through a route of the API that checks that
  the review is still published, then leads to an address valid for five minutes. Moderators have their own route.
- **One request carries the review and its photos.** They are stored before the transaction, which would otherwise hold one of the
  three database connections for seconds, and discarded if the review is refused. If the outcome of the transaction is unknown, the nightly cleanup decides. A review without photo is still sent as JSON.
- **Four submissions with photos are handled at once**, and the others are refused at once with a message to try again. In a trial,
  forty simultaneous submissions exhausted the memory and stopped the whole site; waiting would have held its threads as well.
- **Each photo has a description or is declared decorative.** Nothing can be sent without this choice.
- **Files disappear with their review.** What was missed is erased at startup and each night: files older than a day that no module
  uses. If a module cannot tell, nothing is erased.
- **An empty or badly restored database should not erase the photos** (#23). Nothing is erased, and an error is logged, when the
  database knows none of the stored photos, or when more than twenty of them, and more than a quarter, are unknown to it. These figures
  are a choice: what the cleanup has to erase is only what a failure left behind. In the same way, the reviews left without account are
  kept when none of their authors has an account.

## Consequences

- This protection is partial. Twenty unknown photos or fewer are erased as soon as the database knows one, and the photos of reviews
  are not told apart from those of stadiums. The restore procedure of the README comes first, and photos have no backup yet (#135).
- When the cleanup refuses to erase, photos deleted by their author during a failure of the storage stay in the private bucket, out of
  reach, until someone reads the error, checks the database and raises `app.photos.cleanup-few` for one restart.
- A published review cannot receive photos, and moderators hide a whole review, not one photo.
- The thumbnail of a hidden review can be read for an hour at most by someone who kept its address.
- Dependabot does not follow `cwebp`: its version is to be compared with the published one at each release.
- Without storage, or when it is down, only reviews with photos are refused.
- Faces and number plates are forbidden by the terms of use, not detected.
- Signed addresses change at each visit: the browser downloads the thumbnails again.
- The stadium page shows its ratings in 1.5 s with thirty photos below, for 457 kB (`stadium-page-speed.mjs`, 26 December 2026, on a
  developer's computer). The form is loaded on demand, and the first files are announced in the page.
- The AWS SDK adds memory: recette moved to a 1 GiB instance on 26 December 2026 (ADR 0006).
- A future content security policy (#23) must allow images from the storage.

## Alternatives considered

- **webp-imageio**: last published in 2020 and unable to load on recent Macs.
- **libvips**: has to be installed on the server, which Clever Cloud does not document.
- **Accepting original files**: would need far more memory, and would send the position.
- **Uploading each photo as soon as it is chosen**: files without review to clean up, for little benefit at this size.
