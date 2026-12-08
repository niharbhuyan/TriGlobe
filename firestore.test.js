const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";
const ADMIN_UID = "admin_uid_789";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfilePayload(uid, now) {
  return {
    userId: uid,
    displayName: "Alice Meridian",
    email: "alice@example.com",
    preferredCountry: "US",
    preferredState: "California",
    languageCode: "en",
    themeMode: "DARK",
    biometricLockEnabled: true,
    severeWeatherAlerts: true,
    breakingNewsAlerts: true,
    dataSaverMode: false,
    temperatureUnit: "C",
    quietHoursStart: 22,
    quietHoursEnd: 7,
    watchlistKeywordsCsv: "AI,Climate,Markets",
    createdAt: now,
    updatedAt: now,
  };
}

function validBookmarkPayload(uid, now) {
  return {
    userId: uid,
    articleId: "art_world_001",
    title: "Global Climate Accord Reaches Milestone",
    summary: "Nations finalize grid resilience targets for 2030.",
    offlineBody: "Full offline snapshot text for seamless reading without internet.",
    category: "World",
    countryCode: "US",
    sourceName: "Meridian Wire",
    imageUrl: "https://example.com/hero.jpg",
    tags: ["climate", "policy"],
    personalNote: "Follow up on grid storage specs.",
    aiConciseSummary: "Nations signed 2030 grid resilience targets.",
    readOffline: true,
    createdAt: now,
    updatedAt: now,
  };
}

function validLocationPayload(uid, now) {
  return {
    userId: uid,
    countryCode: "JP",
    countryName: "Japan",
    cityName: "Tokyo",
    zoneId: "Asia/Tokyo",
    latitude: 35.6762,
    longitude: 139.6503,
    displayOrder: 1,
    createdAt: now,
    updatedAt: now,
  };
}

function validAnalyticsPayload(uid, now) {
  return {
    userId: uid,
    eventType: "ARTICLE_READ",
    category: "World",
    countryCode: "US",
    durationSeconds: 45,
    detailLabel: "Top headline",
    createdAt: now,
  };
}

function validTripWorkspacePayload(ownerId, now, memberUids = [ownerId]) {
  return {
    ownerId,
    memberUids,
    title: "Tokyo Spring Press Trip",
    destinationCode: "JP",
    destinationName: "Japan",
    pinnedCityCodes: ["US", "JP"],
    checklistItems: ["[ ] Portable Wi-Fi pickup", "[x] JR Pass voucher"],
    notes: "Meet local bureau at 09:00 JST.",
    createdAt: now,
    updatedAt: now,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, now))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("bookmarks").get()
  );
  await assertFails(unauthDb.collection("admins").doc(ALICE_UID).get());
});

test("Owner can create, read, and partially update UserProfile; shadow fields & immutable mutations fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, created))
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  // Valid partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      themeMode: "LIGHT",
      dataSaverMode: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field / privilege escalation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      role: "admin",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future tampered timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Future User",
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Cross-user isolation blocks Bob from accessing Alice's profile, bookmarks, locations, and analytics", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, now))
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("bm_1")
      .set(validBookmarkPayload(ALICE_UID, now))
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("bookmarks").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("bookmarks").doc("bm_1").delete()
  );
});

test("Owner can CRUD bookmarks, saved_locations, and append analytics_events; @DocumentId 'id' key rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Bookmarks
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("bm_1")
      .set(validBookmarkPayload(ALICE_UID, now))
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("bookmarks").get()
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("bm_1")
      .update({
        summary: "Updated offline summary",
        personalNote: "Reviewed on tablet",
        aiConciseSummary: "Updated Gemini summary",
        readOffline: true,
        updatedAt: new Date(Date.now() - 1000),
      })
  );
  // Reject redundant @DocumentId `id` field
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("bm_2")
      .set({ ...validBookmarkPayload(ALICE_UID, now), id: "bm_2" })
  );

  // Saved Locations
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("saved_locations")
      .doc("loc_jp")
      .set(validLocationPayload(ALICE_UID, now))
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("saved_locations").get()
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("saved_locations")
      .doc("loc_jp")
      .update({
        displayOrder: 2,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Analytics events (append-only, updates denied)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("analytics_events")
      .doc("evt_1")
      .set(validAnalyticsPayload(ALICE_UID, now))
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("analytics_events").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("analytics_events")
      .doc("evt_1")
      .update({ durationSeconds: 999 })
  );
});

test("RBAC: unverified email spoofing fails; verified admin can read monitoring telemetry", async () => {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, now));
    await ctx
      .firestore()
      .collection("users")
      .doc(ALICE_UID)
      .collection("analytics_events")
      .doc("evt_1")
      .set(validAnalyticsPayload(ALICE_UID, now));
  });

  // Spoofed unverified admin email must fail
  const spoofDb = testEnv
    .authenticatedContext("spoof_uid", {
      email: "niharbhuyan@gmail.com",
      email_verified: false,
    })
    .firestore();
  await assertFails(spoofDb.collection("users").get());
  await assertFails(spoofDb.collection("admins").doc("spoof_uid").set({ grantedBy: "self", createdAt: now }));

  // Normal user cannot grant self admin
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("admins").doc(BOB_UID).set({ grantedBy: BOB_UID, createdAt: now }));

  // Verified bootstrapped admin succeeds
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: "niharbhuyan@gmail.com",
      email_verified: true,
    })
    .firestore();
  await assertSucceeds(adminDb.collection("users").get());
  await assertSucceeds(
    adminDb.collection("users").doc(ALICE_UID).collection("analytics_events").get()
  );
});

test("TripWorkspaces: member-scoped collaboration enforces owner privilege, list filtering, and zero-trust isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const carolDb = testEnv.authenticatedContext("carol_uid_999").firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 5000);

  // Unauthenticated access fails
  await assertFails(
    unauthDb.collection("trip_workspaces").doc("ws_tokyo_1").set(validTripWorkspacePayload(ALICE_UID, now))
  );

  // Alice creates workspace and invites Bob
  await assertSucceeds(
    aliceDb.collection("trip_workspaces").doc("ws_tokyo_1").set(validTripWorkspacePayload(ALICE_UID, now, [ALICE_UID, BOB_UID]))
  );

  // @DocumentId 'id' injection fails
  await assertFails(
    aliceDb.collection("trip_workspaces").doc("ws_bad_id").set({ ...validTripWorkspacePayload(ALICE_UID, now), id: "ws_bad_id" })
  );

  // Spoofed ownerId on create fails
  await assertFails(
    bobDb.collection("trip_workspaces").doc("ws_spoof").set(validTripWorkspacePayload(ALICE_UID, now, [ALICE_UID, BOB_UID]))
  );

  // Bob (member) can read & query with array-contains
  await assertSucceeds(bobDb.collection("trip_workspaces").doc("ws_tokyo_1").get());
  await assertSucceeds(bobDb.collection("trip_workspaces").where("memberUids", "array-contains", BOB_UID).get());

  // Unfiltered list query denied
  await assertFails(bobDb.collection("trip_workspaces").get());

  // Carol (non-member) cannot read or update
  await assertFails(carolDb.collection("trip_workspaces").doc("ws_tokyo_1").get());
  await assertFails(
    carolDb.collection("trip_workspaces").doc("ws_tokyo_1").update({
      notes: "Unauthorized edit",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob (member) can update checklist and notes
  await assertSucceeds(
    bobDb.collection("trip_workspaces").doc("ws_tokyo_1").update({
      checklistItems: ["[x] Portable Wi-Fi pickup", "[x] JR Pass voucher"],
      notes: "Checked terminal 3 gate updates.",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob (non-owner member) CANNOT modify memberUids or delete workspace
  await assertFails(
    bobDb.collection("trip_workspaces").doc("ws_tokyo_1").update({
      memberUids: [ALICE_UID, BOB_UID, "carol_uid_999"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("trip_workspaces").doc("ws_tokyo_1").delete());

  // Alice (owner) can add/remove members (while staying in memberUids) and delete workspace
  await assertSucceeds(
    aliceDb.collection("trip_workspaces").doc("ws_tokyo_1").update({
      memberUids: [ALICE_UID, BOB_UID, "carol_uid_999"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Owner cannot drop themselves from memberUids
  await assertFails(
    aliceDb.collection("trip_workspaces").doc("ws_tokyo_1").update({
      memberUids: [BOB_UID],
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(aliceDb.collection("trip_workspaces").doc("ws_tokyo_1").delete());
});
