const fs = require("node:fs");
const path = require("node:path");
const {
  after,
  before,
  beforeEach,
  test
} = require("node:test");
const {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment
} = require("@firebase/rules-unit-testing");
const {
  deleteDoc,
  doc,
  collection,
  getDocs,
  getDoc,
  query,
  orderBy,
  serverTimestamp,
  setDoc,
  updateDoc,
  where,
  writeBatch
} = require("firebase/firestore");

const PROJECT_ID = "demo-lostfoundai";
let testEnvironment;
const emulatorAvailable = Boolean(process.env.FIRESTORE_EMULATOR_HOST);

function activeReport(userId, type) {
  return {
    userId,
    type,
    itemName: "Blue backpack",
    category: "Bag",
    description: "Blue canvas backpack with a patch",
    location: "Central station",
    date: "15/11/2026",
    status: "active",
    createdAt: serverTimestamp()
  };
}

async function seedReport(reportId, userId, type, status = "active") {
  await testEnvironment.withSecurityRulesDisabled(async (context) => {
    await setDoc(
      doc(context.firestore(), "reports", reportId),
      {
        ...activeReport(userId, type),
        status,
        createdAt: new Date(),
        mediaUrls: [],
        mediaPublicIds: []
      }
    );
  });
}

function validMedia(userId, reportId, count) {
  return Array.from({ length: count }, (_, index) => {
    const publicId = `lostfoundai/${userId}/${reportId}/image-${index}`;
    return {
      secureUrl: `https://res.cloudinary.com/dtbcar6yu/image/upload/v1/${publicId}.jpg`,
      publicId,
      mediaType: "image",
      uploadedAt: new Date()
    };
  });
}

async function seedLegacyReport(reportId, userId, type) {
  const media = validMedia(userId, reportId, 9);
  await testEnvironment.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), "reports", reportId), {
      ...activeReport(userId, type),
      status: "active",
      createdAt: new Date(),
      media,
      mediaUrls: media.map((item) => item.secureUrl),
      mediaPublicIds: media.map((item) => item.publicId),
      legacyImportMarker: "preserved"
    });
  });
}

if (emulatorAvailable) {
  before(async () => {
    testEnvironment = await initializeTestEnvironment({
      projectId: PROJECT_ID,
      firestore: {
        rules: fs.readFileSync(
          path.join(__dirname, "..", "..", "firestore.rules"),
          "utf8"
        )
      }
    });
  });

  beforeEach(async () => {
    await testEnvironment.clearFirestore();
  });

  after(async () => {
    await testEnvironment.cleanup();
  });
}

test("reports require authentication and cannot be created for another user", {
  skip: !emulatorAvailable
}, async () => {
  const alice = testEnvironment.authenticatedContext("alice").firestore();
  const anonymous = testEnvironment.unauthenticatedContext().firestore();

  await assertSucceeds(setDoc(
    doc(alice, "reports", "alice-report"),
    activeReport("alice", "lost")
  ));
  await assertFails(setDoc(
    doc(alice, "reports", "spoofed-report"),
    activeReport("bob", "lost")
  ));
  await assertFails(setDoc(
    doc(anonymous, "reports", "anonymous-report"),
    activeReport("anonymous", "lost")
  ));
});

test("active reports are visible to signed-in users but drafts are owner-only", {
  skip: !emulatorAvailable
}, async () => {
  await seedReport("public-report", "alice", "found");
  await seedReport("draft-report", "alice", "found", "draft");

  const alice = testEnvironment.authenticatedContext("alice").firestore();
  const bob = testEnvironment.authenticatedContext("bob").firestore();

  await assertSucceeds(getDoc(doc(bob, "reports", "public-report")));
  await assertSucceeds(getDoc(doc(alice, "reports", "draft-report")));
  await assertFails(getDoc(doc(bob, "reports", "draft-report")));
});

test("users cannot grant themselves an administrator role", {
  skip: !emulatorAvailable
}, async () => {
  const alice = testEnvironment.authenticatedContext("alice", {
    email: "alice@example.test"
  }).firestore();

  await assertFails(setDoc(doc(alice, "users", "alice"), {
    name: "Alice",
    email: "alice@example.test",
    phone: "5550100",
    role: "admin",
    createdAt: serverTimestamp()
  }));
  await assertSucceeds(setDoc(doc(alice, "users", "alice"), {
    name: "Alice",
    email: "alice@example.test",
    phone: "5550100",
    role: "user",
    createdAt: serverTimestamp()
  }));
  await assertSucceeds(updateDoc(doc(alice, "users", "alice"), {
    phone: "5550200"
  }));
  await assertFails(updateDoc(doc(alice, "users", "alice"), {
    role: "admin"
  }));
});

test("users can save only a Cloudinary profile photo stored under their own profile path", {
  skip: !emulatorAvailable
}, async () => {
  const alice = testEnvironment.authenticatedContext("alice", {
    email: "alice@example.test"
  }).firestore();
  const profile = doc(alice, "users", "alice");
  await setDoc(profile, {
    name: "Alice",
    email: "alice@example.test",
    phone: "",
    createdAt: serverTimestamp()
  });

  const publicId = `lostfoundai/alice/profile/${"a".repeat(32)}`;
  await assertSucceeds(updateDoc(profile, {
    photoUrl: `https://res.cloudinary.com/dtbcar6yu/image/upload/v1234567890/${publicId}.jpg`,
    photoPublicId: publicId,
    updatedAt: serverTimestamp()
  }));
  await assertFails(updateDoc(profile, {
    photoUrl: "https://example.com/alice.jpg",
    photoPublicId: publicId,
    updatedAt: serverTimestamp()
  }));
  await assertFails(updateDoc(profile, {
    photoUrl: `https://res.cloudinary.com/dtbcar6yu/image/upload/v1234567890/${publicId}.jpg`,
    photoPublicId: `lostfoundai/bob/profile/${"b".repeat(32)}`,
    updatedAt: serverTimestamp()
  }));
});

test("FCM tokens are private to their owner and strictly validated", {
  skip: !emulatorAvailable
}, async () => {
  const alice = testEnvironment.authenticatedContext("alice").firestore();
  const bob = testEnvironment.authenticatedContext("bob").firestore();
  const aliceToken = doc(alice, "users", "alice", "fcmTokens", "token-hash");
  await assertSucceeds(setDoc(aliceToken, {
    token: "fcm-registration-token",
    platform: "android",
    updatedAt: serverTimestamp()
  }));
  await assertFails(getDoc(doc(bob, "users", "alice", "fcmTokens", "token-hash")));
  await assertFails(setDoc(doc(bob, "users", "alice", "fcmTokens", "spoofed"), {
    token: "another-token",
    platform: "android",
    updatedAt: serverTimestamp()
  }));
  await assertFails(setDoc(doc(alice, "users", "alice", "fcmTokens", "invalid"), {
    token: "another-token",
    platform: "ios",
    updatedAt: serverTimestamp()
  }));
  await assertSucceeds(deleteDoc(aliceToken));
});

test("notification recipients can read and mark their own notifications as read", {
  skip: !emulatorAvailable
}, async () => {
  await testEnvironment.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), "notifications", "alice-notification"), {
      userId: "alice",
      title: "Claim update",
      body: "A claim changed status.",
      type: "claim",
      claimId: "claim-1",
      read: false,
      createdAt: new Date()
    });
  });
  const alice = testEnvironment.authenticatedContext("alice").firestore();
  const bob = testEnvironment.authenticatedContext("bob").firestore();
  const aliceNotification = doc(alice, "notifications", "alice-notification");

  await assertSucceeds(getDoc(aliceNotification));
  await assertFails(getDoc(doc(bob, "notifications", "alice-notification")));
  await assertSucceeds(updateDoc(aliceNotification, { read: true }));
  await assertFails(updateDoc(aliceNotification, { body: "Spoofed notification" }));
  await assertFails(setDoc(doc(alice, "notifications", "spoofed"), {
    userId: "bob",
    title: "Spoofed",
    body: "Not allowed",
    read: false,
    createdAt: serverTimestamp()
  }));
});

test("the trusted admin claim grants review access", {
  skip: !emulatorAvailable
}, async () => {
  await seedReport("review-report", "alice", "found");

  const moderator = testEnvironment.authenticatedContext("moderator", {
    admin: true
  }).firestore();
  await assertSucceeds(updateDoc(
    doc(moderator, "reports", "review-report"),
    { status: "resolved" }
  ));
});

test("only trusted admins can review all claims and change claim status", {
  skip: !emulatorAvailable
}, async () => {
  await seedReport("admin-review-report", "finder", "found");
  await testEnvironment.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), "claims", "admin-review-claim"), {
      reportId: "admin-review-report",
      reportName: "Blue backpack",
      claimantId: "claimant",
      reportOwnerId: "finder",
      status: "Pending",
      createdAt: new Date()
    });
  });
  const moderator = testEnvironment.authenticatedContext("moderator", {
    admin: true
  }).firestore();
  const claimant = testEnvironment.authenticatedContext("claimant").firestore();

  await assertSucceeds(getDocs(query(
    collection(moderator, "claims"),
    orderBy("createdAt", "desc")
  )));
  await assertSucceeds(updateDoc(
    doc(moderator, "claims", "admin-review-claim"),
    { status: "Under Review", updatedAt: serverTimestamp() }
  ));
  await assertFails(getDocs(collection(claimant, "claims")));
});

test("report flags are private to their reporter and trusted admins", {
  skip: !emulatorAvailable
}, async () => {
  await seedReport("flagged-report", "owner", "found");
  const reporter = testEnvironment.authenticatedContext("reporter").firestore();
  const owner = testEnvironment.authenticatedContext("owner").firestore();
  const moderator = testEnvironment.authenticatedContext("moderator", {
    admin: true
  }).firestore();
  const reportFlag = doc(
    reporter,
    "moderation_reports",
    "flagged-report",
    "reporters",
    "reporter"
  );
  const flagData = {
    reportId: "flagged-report",
    reporterId: "reporter",
    reason: "Possible scam",
    details: "The listing asks for payment before returning the item.",
    status: "open",
    createdAt: serverTimestamp()
  };

  await assertSucceeds(setDoc(reportFlag, flagData));
  await assertSucceeds(getDoc(reportFlag));
  await assertFails(getDoc(doc(
    owner,
    "moderation_reports",
    "flagged-report",
    "reporters",
    "reporter"
  )));
  await assertSucceeds(getDoc(doc(
    moderator,
    "moderation_reports",
    "flagged-report",
    "reporters",
    "reporter"
  )));
  await assertFails(setDoc(reportFlag, flagData));
  await assertFails(updateDoc(reportFlag, { status: "dismissed" }));
  await assertFails(setDoc(
    doc(owner, "moderation_reports", "flagged-report", "reporters", "owner"),
    { ...flagData, reporterId: "owner" }
  ));
  await assertFails(setDoc(
    doc(reporter, "moderation_reports", "missing-report", "reporters", "reporter"),
    { ...flagData, reportId: "missing-report" }
  ));
  await assertSucceeds(updateDoc(
    doc(
      moderator,
      "moderation_reports",
      "flagged-report",
      "reporters",
      "reporter"
    ),
    {
      status: "dismissed",
      reviewedAt: serverTimestamp(),
      reviewedBy: "moderator"
    }
  ));
});

test("owners can attach a bounded media list to drafts and delete only their reports", {
  skip: !emulatorAvailable
}, async () => {
  await seedReport("alice-report", "alice", "lost");
  await seedReport("alice-draft", "alice", "lost", "draft");
  await seedReport("alice-delete", "alice", "lost");
  await seedLegacyReport("legacy-report", "alice", "found");

  const alice = testEnvironment.authenticatedContext("alice").firestore();
  const bob = testEnvironment.authenticatedContext("bob").firestore();

  await assertSucceeds(updateDoc(doc(alice, "reports", "alice-report"), {
    description: "Updated details"
  }));
  await assertSucceeds(updateDoc(doc(alice, "reports", "legacy-report"), {
    description: "Legacy report edited without changing its media arrays"
  }));
  await assertFails(updateDoc(doc(bob, "reports", "alice-report"), {
    description: "Changed by another user"
  }));
  await assertFails(updateDoc(doc(alice, "reports", "alice-report"), {
    type: "found"
  }));
  await assertFails(updateDoc(doc(alice, "reports", "alice-report"), {
    media: [{
      secureUrl: "https://res.cloudinary.com/dtbcar6yu/image/upload/fake.jpg",
      publicId: "lostfoundai/alice/alice-report/fake",
      mediaType: "image",
      uploadedAt: new Date()
    }]
  }));
  await assertSucceeds(updateDoc(doc(alice, "reports", "alice-draft"), {
    media: [{
      secureUrl: "https://res.cloudinary.com/dtbcar6yu/image/upload/v1/lostfoundai/alice/alice-draft/image1.jpg",
      publicId: "lostfoundai/alice/alice-draft/image1",
      mediaType: "image",
      uploadedAt: new Date()
    }],
    updatedAt: serverTimestamp()
  }));
  await assertFails(updateDoc(doc(bob, "reports", "alice-draft"), {
    media: validMedia("bob", "alice-draft", 1)
  }));
  await assertSucceeds(updateDoc(doc(alice, "reports", "alice-draft"), {
    media: validMedia("alice", "alice-draft", 8)
  }));
  await assertFails(updateDoc(doc(alice, "reports", "alice-draft"), {
    media: validMedia("alice", "alice-draft", 9)
  }));
  await assertFails(deleteDoc(doc(bob, "reports", "alice-delete")));
  await assertSucceeds(deleteDoc(doc(alice, "reports", "alice-delete")));
});

test("claim verification is private to the claimant, report owner, and admins", {
  skip: !emulatorAvailable
}, async () => {
  await seedReport("found-report", "finder", "found");

  const claimant = testEnvironment.authenticatedContext("claimant").firestore();
  const finder = testEnvironment.authenticatedContext("finder").firestore();
  const stranger = testEnvironment.authenticatedContext("stranger").firestore();
  const claimRef = doc(claimant, "claims", "claim-1");

  await assertFails(setDoc(doc(claimant, "claims", "spoofed-claim"), {
    reportId: "found-report",
    reportName: "Different item",
    claimantId: "claimant",
    status: "Pending",
    createdAt: serverTimestamp()
  }));
  await assertSucceeds(setDoc(claimRef, {
    reportId: "found-report",
    reportName: "Blue backpack",
    claimantId: "claimant",
    reportOwnerId: "finder",
    status: "Pending",
    createdAt: serverTimestamp()
  }));
  await assertSucceeds(setDoc(
    doc(claimant, "claims", "claim-1", "private", "verification"),
    {
      verificationInfo: "Distinctive scratch on the left side",
      updatedAt: serverTimestamp()
    }
  ));

  await assertSucceeds(getDoc(doc(finder, "claims", "claim-1")));
  await assertSucceeds(getDocs(query(
    collection(claimant, "claims"),
    where("claimantId", "==", "claimant")
  )));
  await assertSucceeds(getDocs(query(
    collection(finder, "claims"),
    where("reportId", "==", "found-report")
  )));
  await assertFails(getDoc(doc(stranger, "claims", "claim-1")));
  await assertSucceeds(getDoc(
    doc(finder, "claims", "claim-1", "private", "verification")
  ));
  await assertFails(getDoc(
    doc(stranger, "claims", "claim-1", "private", "verification")
  ));
  await assertFails(updateDoc(claimRef, {
    status: "Approved",
    updatedAt: serverTimestamp()
  }));
  await assertSucceeds(updateDoc(
    doc(finder, "claims", "claim-1"),
    { status: "Under Review", updatedAt: serverTimestamp() }
  ));
  await assertSucceeds(updateDoc(
    doc(finder, "claims", "claim-1"),
    { status: "Approved", updatedAt: serverTimestamp() }
  ));
  const returnBatch = writeBatch(finder);
  returnBatch.update(doc(finder, "claims", "claim-1"), {
    status: "Returned",
    updatedAt: serverTimestamp()
  });
  returnBatch.update(doc(finder, "reports", "found-report"), {
    status: "returned",
    updatedAt: serverTimestamp()
  });
  // Client is strictly forbidden from directly transitioning status to Returned.
  // Must use completeHandover Cloud Function and atomic transaction.
  await assertFails(returnBatch.commit());
});

test("claimants can remove a pending claim after its found report is deleted", {
  skip: !emulatorAvailable
}, async () => {
  await seedReport("orphaned-report", "finder", "found");

  const claimant = testEnvironment.authenticatedContext("claimant").firestore();
  const finder = testEnvironment.authenticatedContext("finder").firestore();
  const claimRef = doc(claimant, "claims", "orphaned-claim");
  await assertSucceeds(setDoc(claimRef, {
    reportId: "orphaned-report",
    reportName: "Blue backpack",
    claimantId: "claimant",
    reportOwnerId: "finder",
    status: "Pending",
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp()
  }));
  await assertSucceeds(setDoc(
    doc(claimant, "claims", "orphaned-claim", "private", "verification"),
    {
      verificationInfo: "There is a keychain inside",
      updatedAt: serverTimestamp()
    }
  ));
  await assertSucceeds(deleteDoc(doc(finder, "reports", "orphaned-report")));
  await assertSucceeds(deleteDoc(doc(
    claimant,
    "claims",
    "orphaned-claim",
    "private",
    "verification"
  )));
  await assertSucceeds(deleteDoc(claimRef));
});

test("claim contacts can only be shared and read by participants after approval", {
  skip: !emulatorAvailable
}, async () => {
  await seedReport("contact-report", "finder", "found");

  const claimant = testEnvironment.authenticatedContext("claimant").firestore();
  const finder = testEnvironment.authenticatedContext("finder").firestore();
  const stranger = testEnvironment.authenticatedContext("stranger").firestore();
  const claimRef = doc(claimant, "claims", "contact-claim");
  await assertSucceeds(setDoc(claimRef, {
    reportId: "contact-report",
    reportName: "Blue backpack",
    claimantId: "claimant",
    reportOwnerId: "finder",
    status: "Pending",
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp()
  }));

  const claimantContact = doc(
    claimant,
    "claims",
    "contact-claim",
    "contacts",
    "claimant"
  );
  const finderContact = doc(
    finder,
    "claims",
    "contact-claim",
    "contacts",
    "finder"
  );
  await assertFails(setDoc(claimantContact, {
    userId: "claimant",
    phone: "+14155550123",
    updatedAt: serverTimestamp()
  }));
  await assertFails(getDoc(finderContact));

  await assertSucceeds(updateDoc(
    doc(finder, "claims", "contact-claim"),
    { status: "Approved", updatedAt: serverTimestamp() }
  ));
  await assertSucceeds(setDoc(claimantContact, {
    userId: "claimant",
    phone: "+14155550123",
    updatedAt: serverTimestamp()
  }));
  await assertSucceeds(setDoc(finderContact, {
    userId: "finder",
    phone: "02079460123",
    updatedAt: serverTimestamp()
  }));
  await assertSucceeds(getDoc(finderContact));
  await assertSucceeds(getDoc(claimantContact));
  await assertFails(getDoc(doc(
    stranger,
    "claims",
    "contact-claim",
    "contacts",
    "claimant"
  )));
  await assertFails(setDoc(doc(
    claimant,
    "claims",
    "contact-claim",
    "contacts",
    "finder"
  ), {
    userId: "finder",
    phone: "+14155550123",
    updatedAt: serverTimestamp()
  }));
  await assertFails(updateDoc(claimantContact, {
    phone: "123456",
    updatedAt: serverTimestamp()
  }));
  await assertSucceeds(deleteDoc(claimantContact));
});

test("submitted claim messages are private, sender-bound, and immutable", {
  skip: !emulatorAvailable
}, async () => {
  await seedReport("chat-report", "finder", "found");

  const claimant = testEnvironment.authenticatedContext("claimant").firestore();
  const finder = testEnvironment.authenticatedContext("finder").firestore();
  const stranger = testEnvironment.authenticatedContext("stranger").firestore();
  const claimRef = doc(claimant, "claims", "chat-claim");
  await assertSucceeds(setDoc(claimRef, {
    reportId: "chat-report",
    reportName: "Blue backpack",
    claimantId: "claimant",
    reportOwnerId: "finder",
    status: "Pending",
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp()
  }));

  const claimantMessage = doc(
    claimant,
    "claims",
    "chat-claim",
    "messages",
    "claimant-message"
  );
  await assertSucceeds(setDoc(claimantMessage, {
    senderId: "claimant",
    text: "Is this the backpack?",
    createdAt: serverTimestamp()
  }));
  await assertSucceeds(getDoc(doc(
    finder,
    "claims",
    "chat-claim",
    "messages",
    "claimant-message"
  )));
  await assertFails(getDoc(doc(
    stranger,
    "claims",
    "chat-claim",
    "messages",
    "claimant-message"
  )));

  await assertSucceeds(updateDoc(doc(finder, "claims", "chat-claim"), {
    status: "Under Review",
    updatedAt: serverTimestamp()
  }));
  await assertSucceeds(setDoc(doc(
    finder,
    "claims",
    "chat-claim",
    "messages",
    "finder-pending-message"
  ), {
    senderId: "finder",
    text: "Can you describe the patch?",
    createdAt: serverTimestamp()
  }));

  await assertSucceeds(updateDoc(doc(finder, "claims", "chat-claim"), {
    status: "Approved",
    updatedAt: serverTimestamp()
  }));
  const rejectedClaim = doc(claimant, "claims", "rejected-chat-claim");
  await assertSucceeds(setDoc(rejectedClaim, {
    reportId: "chat-report",
    reportName: "Blue backpack",
    claimantId: "claimant",
    reportOwnerId: "finder",
    status: "Pending",
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp()
  }));
  await assertSucceeds(updateDoc(
    doc(finder, "claims", "rejected-chat-claim"),
    { status: "Rejected", updatedAt: serverTimestamp() }
  ));
  await assertFails(setDoc(doc(
    claimant,
    "claims",
    "rejected-chat-claim",
    "messages",
    "rejected-message"
  ), {
    senderId: "claimant",
    text: "Rejected claims cannot chat.",
    createdAt: serverTimestamp()
  }));
  await assertSucceeds(setDoc(doc(
    finder,
    "claims",
    "chat-claim",
    "messages",
    "finder-message"
  ), {
    senderId: "finder",
    text: "Please describe the patch on it.",
    createdAt: serverTimestamp()
  }));
  await assertFails(setDoc(doc(
    claimant,
    "claims",
    "chat-claim",
    "messages",
    "spoofed-message"
  ), {
    senderId: "finder",
    text: "Forged sender",
    createdAt: serverTimestamp()
  }));
  await assertFails(setDoc(doc(
    claimant,
    "claims",
    "chat-claim",
    "messages",
    "oversized-message"
  ), {
    senderId: "claimant",
    text: "x".repeat(2001),
    createdAt: serverTimestamp()
  }));

  await assertSucceeds(getDoc(claimantMessage));
  await assertSucceeds(getDoc(doc(
    finder,
    "claims",
    "chat-claim",
    "messages",
    "claimant-message"
  )));
  await assertSucceeds(getDocs(collection(
    claimant,
    "claims",
    "chat-claim",
    "messages"
  )));
  await assertFails(getDoc(doc(
    stranger,
    "claims",
    "chat-claim",
    "messages",
    "claimant-message"
  )));
  await assertFails(getDocs(collection(
    stranger,
    "claims",
    "chat-claim",
    "messages"
  )));
  await assertFails(setDoc(doc(
    stranger,
    "claims",
    "chat-claim",
    "messages",
    "stranger-message"
  ), {
    senderId: "stranger",
    text: "Not allowed",
    createdAt: serverTimestamp()
  }));
  await assertFails(updateDoc(claimantMessage, { text: "Edited message" }));
  await assertFails(deleteDoc(claimantMessage));
});

test("signed-in users can read generated match suggestions but cannot write them", {
  skip: !emulatorAvailable
}, async () => {
  await testEnvironment.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), "matches", "match-1"), {
      lostReportId: "lost-report",
      foundReportId: "found-report",
      scorePercent: 75,
      reasons: ["matching category"]
    });
  });

  const user = testEnvironment.authenticatedContext("viewer").firestore();
  const anonymous = testEnvironment.unauthenticatedContext().firestore();
  await assertSucceeds(getDoc(doc(user, "matches", "match-1")));
  await assertFails(getDoc(doc(anonymous, "matches", "match-1")));
  await assertFails(setDoc(doc(user, "matches", "forged"), {
    lostReportId: "lost-report",
    foundReportId: "found-report",
    scorePercent: 100,
    reasons: []
  }));
});
