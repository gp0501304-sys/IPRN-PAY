# IPRN PAY Firebase usage policy

## Data and security rules
- Keep Firebase Authentication as the login authority.
- Always verify the current account role and active status from the server at login; cached role data must never grant admin access.
- Keep Firestore as the authoritative database for users, access status, account requests, warnings, panel website configuration, and presence.
- Preserve all existing required Firestore reads and writes when optimizing usage. Reduce unnecessary traffic through cache-first reads, pagination, and deduplicated writes; do not remove required functionality.
- Never store passwords, Firebase credentials, or authoritative payment balances in local cache or Firebase Storage.

## Cache-first behavior
- The Android Firestore SDK persistent disk cache is enabled by default.
- Panel settings and admin list screens should read from `Source.CACHE` first.
- A cache miss falls back to the server so first-time users still receive data.
- Provide an explicit server refresh for users/admins who need the newest data.
- Paginate account requests and user records in pages of 20; fetch additional pages only when requested.
- Keep admin warnings live because they are security/operational messages.

## Writes and presence
- Preserve all create/update/delete actions and let Firestore's offline write queue synchronize pending writes.
- Avoid writing an unchanged presence state repeatedly during the same Activity lifecycle.
- Keep Firestore security rules authoritative for admin-only writes.

## Firebase Storage
- Use Storage for uploaded files, images, and attachments only when the app actually has those features.
- Do not move structured records, user roles, access flags, or payment state into Storage; Storage is not a database and downloads still consume quota.
- Do not add Storage dependencies or uploads that have no user-facing feature.

## Plan compatibility
- Keep the implementation compatible with Firebase Spark where practical.
- Do not introduce Cloud Functions without explicit approval.
