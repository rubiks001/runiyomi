# Online publishing: design

Status: built, in the app and on the website (site/authors.js, site/admin.js, site/works.js, site/originals.js). This page is the
plan from before that. Where it differs from the code, the code is right. As built:

- An admin looks at the first chapter of a new author, and at every 18+ manga. Later chapters are out at once.
- 200 pages and 30 MB for a chapter, 5 MB for a page, 500 MB and 20 manga for an author, 30 chapters a day.
- Everyone together stops at 9 GB, and at a number of writes and opened pages a day, so that the free plan is never left.
- Phones and browsers make pages smaller before they send them. The bucket is private, and only the server can read it.
- Readers report without an account. Admins take a chapter or a whole manga away at once, and can give it back for 30 days.
- Uploading and 18+ manga have a switch each, under Settings on the admin page. Both are off until they're turned on.

Creators can publish their own manga through Runiyomi. An admin reviews every upload before
readers can see it. Reading never needs an account, and the local app works without any of this.

## Roles

| Role | Can do |
|---|---|
| Reader | Read and report published work, without an account |
| Publisher | Upload and edit their own work, submit it for review, see decisions, appeal, unpublish |
| Admin | Accept or refuse applications, review, approve, reject, take down, suspend and ban publishers |
| Owner | Everything an admin can do, plus add and remove admins |

## Life of an upload

    Draft -> In review -> Published -> Taken down
                 |
                 +-> Changes needed / Rejected -> fix and resubmit, or appeal

- Only the publisher and admins can see work that is not published.
- Publishers can upload a whole series at once. A batch is reviewed together, and an admin can approve
  some chapters and return others.
- A new series is always reviewed first, even from a trusted publisher. Their later chapters and edits
  go public at once and are spot-checked.
- For new publishers, every new chapter and every change to published pages is reviewed. The approved version stays
  online while an edit waits.
- The server enforces this. Unapproved images have no public address.
- A rejection always includes a reason the publisher can act on.
- Another admin handles an appeal where possible.

## Rules

- Original work, or work the publisher has permission to publish. They confirm this on every submission.
- Adult work is allowed when it is marked 18+. Readers only see it after turning it on. Never anything sexual with minors, or with
  real people without their consent.
- Work that AI made in part or in full says so.
- Suspected sexual content involving minors is never handled as an ordinary rejection. It is locked,
  the account is suspended, and it is reported to the authorities as the law requires.

## Publisher accounts and bans

Applying:

- Publisher accounts are applied for on the website (/authors/) and start only when an admin accepts them.
- An application asks for a pen name, a verified email, and a sample or a link to earlier work.
- The applicant is told the decision, with a reason if refused, and can apply again after 30 days.
- One open application per device and per email. Applications pause when 50 are waiting.
- An accepted account is still a new publisher: its batches are reviewed as described above.

Device check:

- Only people who apply for or use a publisher account have a device ID sent. Readers and local users never do.
- The app says so before the application is sent. The server stores a keyed hash, not the ID itself.
- A device ID is one signal, not proof. A factory reset, another device or a modified app can change it,
  so it is used together with admin approval, email and network checks.

Suspensions and bans:

- Automatic checks can only suspend an account for a while and alert an admin. Only a person can ban.
- A ban is permanent. It closes the account and blocks the device and email from applying or signing in.
- The person is told why and how to appeal, because phones are shared, resold and sometimes flagged by mistake.
- A ban covers publisher features only.

Open question: the owner suggested that a ban should also stop the app working locally. Not included for now.

## Protection against overload and sabotage

Images are kept in file storage, never in the database. The database holds only small text records
(titles, page order, status), so uploads can't fill it.

Starting limits, all adjustable by the owner without an app update:

Two separate things decide what a publisher can do. Trust is earned and can't be bought; the plan
only changes storage.

| Trust | Batches waiting for review | When new chapters go public |
|---|---|---|
| New | 1, with any number of chapters | After an admin approves the batch |
| Trusted | 5 | At once, then spot-checked by an admin |

| Plan | Storage | Uploaded per day |
|---|---|---|
| Free | 500 MB, roughly 40 chapters | 500 MB |
| Pro (proposed: $5 a month) | 10 GB, roughly 800 chapters | 2 GB |

The chapter estimates assume 30 pages of about 400 KB. Every plan allows 300 pages per chapter and
10 MB per page before compression.

Limits for the whole service:

- All free accounts together: 8 GB, of which unpublished uploads may use 2 GB. This stays inside
  Cloudflare R2's free 10 GB (checked 2026-12-30) with room to spare, and fits 16 creators at their full 500 MB.
- Each Pro member adds their own 10 GB on top, paid for by their subscription.
- New uploads pause at any of these limits; reading continues. Cloudflare charges for use above the free
  amount instead of stopping, so these limits have to be enforced by our own server.
- Raising the free total is the owner's decision. At $0.015 per GB a month, each extra 100 GB costs about $1.50 a month.
- Waiting submissions: 30. After that, creators can save drafts but not submit.
- The owner is alerted at 50%, 80% and 100% of each limit.
- The owner can pause sign-ups or uploads with one switch.

How the server enforces them:

- Space is reserved before an upload starts, and the upload is refused if it doesn't fit. Limits are
  never checked only in the app, because a modified app could skip that.
- Upload links work once, expire quickly and accept only the reserved size.
- Pixel dimensions are checked before an image is opened, so a small file can't expand to a huge one.
- Every account needs a verified email, a bot check and an admin's approval, with limits per network and
  per device, so making many accounts doesn't multiply the allowance.
- Unfinished uploads are removed after 24 hours, and rejected work 30 days after the decision or
  appeal. Untouched drafts are removed after 60 days, with an email warning first.
- Published work is stored apart from unreviewed uploads and served from a cache.
- The database is backed up daily, and published images are copied to a drive
  outside Cloudflare, so the copies don't use the free allowance.

## Pro plan (proposed, price not final)

- The app, reading and publishing stay free. Pro only adds storage.
- Pro never skips or speeds up review.
- If Pro ends, published work stays online. The publisher can't upload more until they are back under
  the free limit or renew.
- Payments go through a payment provider on the website. Runiyomi never stores card details.
- Build it after free publishing works and creators are reaching the limit.

## Helping admins

- Automatic checks run first: file type, size, duplicates of earlier rejected or removed pages,
  and flags for likely explicit content. They sort the queue; a person decides.
- An admin can mark a publisher as trusted after a few approved batches, and remove that after a violation.
- The owner is the only admin at launch, so the review queue is kept short on purpose.
- Every admin action is logged with who, when and why.
- Admin accounts require two-step sign-in.

## Needed even with admin review

- A public copyright complaint form, because no admin will recognise every work
- Terms, content rules and a privacy policy
- Images re-encoded on upload, which also removes hidden data such as location
- Billing alerts with the hosting provider, as a backup to the storage limits above
- Legal advice before opening to the public

## Build order

1. Applications, accounts, uploads and drafts
2. Review queue, decisions and appeals
3. Public section in the app and on the website, with reports and takedowns
4. Trial with a few creators, then open applications to everyone
