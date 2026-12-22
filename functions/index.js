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


// Referral data is served only through authenticated callable functions. API tokens
// remain on the server and are never returned to the Android client.
async function requireActiveUser(request) {
  if (!request.auth) throw new HttpsError("unauthenticated", "Please sign in.");
  const snap = await db.collection("users").doc(request.auth.uid).get();
  if (!snap.exists || snap.get("status") !== "active" || !["admin", "user", "client"].includes(String(snap.get("role") || "").toLowerCase())) {
    throw new HttpsError("permission-denied", "Active account required.");
  }
  return { uid: request.auth.uid, role: String(snap.get("role") || "").toLowerCase() };
}

exports.saveReferralAssignment = onCall(async (request) => {
  const actor = await requireActiveUser(request);
  if (actor.role !== "admin") throw new HttpsError("permission-denied", "Administrator access required.");
  const referrerUid = requiredString(request.data.referrerUid, "Referring user ID");
  const referredUid = requiredString(request.data.referredUid, "Referred client ID");
  const commissionPercent = Number(request.data.commissionPercent);
  if (!Number.isFinite(commissionPercent) || commissionPercent < 0 || commissionPercent > 100) {
    throw new HttpsError("invalid-argument", "Commission must be between 0 and 100.");
  }
  if (referrerUid === referredUid) throw new HttpsError("invalid-argument", "A user cannot refer themselves.");
  const [referrer, referred, api] = await Promise.all([
    db.collection("users").doc(referrerUid).get(),
    db.collection("users").doc(referredUid).get(),
    db.collection("privateClientApiConfigs").doc(referredUid).get()
  ]);
  if (!referrer.exists || referrer.get("status") !== "active" || !referred.exists || referred.get("status") !== "active") {
    throw new HttpsError("not-found", "Both referring and referred accounts must exist and be active.");
  }
  if (String(referrer.get("role") || "").toLowerCase() === "admin" || String(referred.get("role") || "").toLowerCase() === "admin") {
    throw new HttpsError("invalid-argument", "Administrator accounts cannot be referral clients.");
  }
  if (!api.exists || api.get("enabled") !== true || !String(api.get("token") || "").trim()) {
    throw new HttpsError("failed-precondition", "Connect the referred client's Phonyva API in Users → API Management first.");
  }
  const id = referrerUid + "_" + referredUid;
  await db.collection("referralAssignments").doc(id).set({
    referrerUid, referredUid, commissionPercent, enabled: true,
    updatedAt: FieldValue.serverTimestamp()
  }, { merge: true });
  return { success: true, id };
});

exports.getReferralSnapshot = onCall(async (request) => {
  const actor = await requireActiveUser(request);
  let query = db.collection("referralAssignments").where("enabled", "==", true);
  if (actor.role !== "admin") query = query.where("referrerUid", "==", actor.uid);
  const assignments = await query.get();
  const rows = await Promise.all(assignments.docs.map(async (assignment) => {
    const data = assignment.data();
    const [referrerSnap, referredSnap, apiSnap] = await Promise.all([
      db.collection("users").doc(data.referrerUid).get(),
      db.collection("users").doc(data.referredUid).get(),
      db.collection("privateClientApiConfigs").doc(data.referredUid).get()
    ]);
    let balance = 0;
    let currency = "USD";
    let apiStatus = "unavailable";
    const token = apiSnap.exists && apiSnap.get("enabled") === true ? String(apiSnap.get("token") || "").trim() : "";
    if (token) {
      try {
        const response = await fetch("https://panel.phonyva.com/api/v1/balance", {
          method: "GET",
          headers: { Authorization: "Bearer " + token, Accept: "application/json" },
          signal: AbortSignal.timeout(20000)
        });
        if (!response.ok) throw new Error("Phonyva balance request failed.");
        const payload = await response.json();
        const dataRows = Array.isArray(payload.data) ? payload.data : [];
        const preferred = dataRows.find((entry) => String(entry.currency || "").toUpperCase() === "USD") || dataRows[0];
        if (preferred) {
          currency = String(preferred.currency || "USD").toUpperCase();
          const available = Number(preferred.available || 0);
          const processing = Number(preferred.processing || 0);
          balance = (Number.isFinite(available) ? available : 0) + (Number.isFinite(processing) ? processing : 0);
          apiStatus = "connected";
        } else apiStatus = "no_balance";
      } catch (_) { apiStatus = "api_error"; }
    }
    return {
      id: assignment.id,
      referrerUid: data.referrerUid,
      referrerName: referrerSnap.exists ? String(referrerSnap.get("fullName") || referrerSnap.get("name") || referrerSnap.get("email") || data.referrerUid) : data.referrerUid,
      referredUid: data.referredUid,
      referredName: referredSnap.exists ? String(referredSnap.get("fullName") || referredSnap.get("name") || referredSnap.get("email") || data.referredUid) : data.referredUid,
      commissionPercent: Number(data.commissionPercent || 0),
      currency, balance, apiStatus
    };
  }));
  return { referrals: rows };
});
