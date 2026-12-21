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

## Admin-controlled app updates
- Store the current mandatory release in the single the existing `appSettings/panel` document's `update*` fields Firestore document.
- Signed-in app sessions attach one document snapshot listener; the Android SDK uses its local cache first and receives live changes without polling.
- Only active admins may publish or disable an update through the existing `appSettings/panel` admin-only write rule.
- Publishing is one document write; do not create per-user update documents or repeatedly poll Firestore.
- Users are gated only when the published mandatory version code is higher than their installed version. The APK is downloaded from the HTTPS GitHub Release asset URL supplied by the admin.
- Android's package installer enforces matching signing certificates and asks the user to confirm installation; existing app data remains with an in-place signed update.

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
