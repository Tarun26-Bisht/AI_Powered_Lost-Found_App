const admin = require("firebase-admin");

async function main() {
  const [action, uid, projectId] = process.argv.slice(2);
  if (!["grant", "revoke"].includes(action) || !uid || !projectId) {
    throw new Error(
      "Usage: node scripts/manageAdminClaim.js <grant|revoke> <firebase-auth-uid> <project-id>"
    );
  }

  admin.initializeApp({
    credential: admin.credential.applicationDefault(),
    projectId
  });

  const user = await admin.auth().getUser(uid);
  const claims = { ...(user.customClaims || {}) };
  if (action === "grant") {
    claims.admin = true;
  } else {
    delete claims.admin;
  }
  await admin.auth().setCustomUserClaims(uid, claims);
  console.log(
    `${action === "grant" ? "Granted" : "Revoked"} admin access for ${uid} in ${projectId}.`
  );
}

main().catch((error) => {
  console.error("Could not update the administrator claim:", error.message);
  process.exitCode = 1;
});
