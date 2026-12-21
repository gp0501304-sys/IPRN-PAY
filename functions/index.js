const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { initializeApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");

initializeApp();
const db = getFirestore();
const auth = getAuth();

async function requireAdmin(request) {
  if (!request.auth) throw new HttpsError("unauthenticated", "Please sign in.");
  const snap = await db.collection("users").doc(request.auth.uid).get();
  if (!snap.exists || snap.get("role") !== "admin" || snap.get("status") !== "active") {
    throw new HttpsError("permission-denied", "Administrator access required.");
  }
}
function requiredString(value, label) {
  if (typeof value !== "string" || !value.trim()) throw new HttpsError("invalid-argument", label + " is required.");
  return value.trim();
}

exports.createUser = onCall(async (request) => {
  await requireAdmin(request);
  const fullName = requiredString(request.data.fullName, "Full name");
  const email = requiredString(request.data.email, "Email").toLowerCase();
  const password = requiredString(request.data.password, "Password");
  if (password.length < 6) throw new HttpsError("invalid-argument", "Password must be at least 6 characters.");
  let created;
  try {
    created = await auth.createUser({ email, password, displayName: fullName, disabled: false });
    await db.collection("users").doc(created.uid).set({
      fullName, email, mobile: String(request.data.mobile || ""),
      role: "user", status: "active", createdAt: FieldValue.serverTimestamp()
    });
    return { uid: created.uid };
  } catch (error) {
    if (created) await auth.deleteUser(created.uid).catch(() => {});
    if (error instanceof HttpsError) throw error;
    throw new HttpsError("internal", error.message || "Could not create account.");
  }
});

exports.updateUserName = onCall(async (request) => {
  await requireAdmin(request);
  const uid = requiredString(request.data.uid, "User ID");
  const fullName = requiredString(request.data.fullName, "Full name");
  const profile = db.collection("users").doc(uid);
  const snap = await profile.get();
  if (!snap.exists || snap.get("role") === "admin") throw new HttpsError("not-found", "User profile not found or protected.");
  await profile.update({ fullName, updatedAt: FieldValue.serverTimestamp() });
  await auth.updateUser(uid, { displayName: fullName });
  return { success: true };
});

exports.setUserStatus = onCall(async (request) => {
  await requireAdmin(request);
  const uid = requiredString(request.data.uid, "User ID");
  const status = requiredString(request.data.status, "Status");
  if (!["active", "blocked", "suspended"].includes(status)) throw new HttpsError("invalid-argument", "Invalid status.");
  const profile = db.collection("users").doc(uid);
  const snap = await profile.get();
  if (!snap.exists || snap.get("role") === "admin") throw new HttpsError("not-found", "User profile not found or protected.");
  await profile.update({ status, updatedAt: FieldValue.serverTimestamp() });
  await auth.updateUser(uid, { disabled: status !== "active" });
  return { success: true };
});

exports.deleteUser = onCall(async (request) => {
  await requireAdmin(request);
  const uid = requiredString(request.data.uid, "User ID");
  if (uid === request.auth.uid) throw new HttpsError("failed-precondition", "You cannot delete your own administrator account.");
  const profile = db.collection("users").doc(uid);
  const snap = await profile.get();
  if (!snap.exists || snap.get("role") === "admin") throw new HttpsError("not-found", "User profile not found or protected.");
  await auth.deleteUser(uid);
  await profile.delete();
  await db.collection("userWarnings").doc(uid).delete().catch(() => {});
  return { success: true };
});

exports.setUserWarning = onCall(async (request) => {
  await requireAdmin(request);
  const uid = requiredString(request.data.uid, "User ID");
  const enabled = request.data.enabled === true;
  const mode = request.data.mode === "permanent" ? "permanent" : "temporary";
  const title = String(request.data.title || "").trim();
  const message = String(request.data.message || "").trim();
  const duration = Math.max(1, Math.min(Number(request.data.durationMinutes) || 60, 525600));
  const profile = await db.collection("users").doc(uid).get();
  if (!profile.exists || profile.get("role") === "admin") throw new HttpsError("not-found", "User profile not found or protected.");
  await db.collection("userWarnings").doc(uid).set({
    enabled, title, message, mode,
    expiresAt: enabled && mode === "temporary" ? Date.now() + duration * 60000 : null,
    updatedAt: FieldValue.serverTimestamp()
  });
  return { success: true };
});
