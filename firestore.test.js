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

test("ArticlePolls: atomic batch/transaction voting, vote switching, tamper resistance, and voter isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 5000);
  const pollId = "poll_art_world_001";

  const basePoll = {
    articleId: "art_world_001",
    countryCode: "US",
    category: "World",
    question: "How significant is this global climate agreement?",
    options: ["Major breakthrough", "Positive step", "Needs stronger targets"],
    option0Votes: 1,
    option1Votes: 0,
    option2Votes: 0,
    option3Votes: 0,
    totalVotes: 1,
    createdBy: ALICE_UID,
    createdAt: now,
    updatedAt: now,
  };

  // 1. Unauthenticated read/write must fail
  await assertFails(unauthDb.collection("article_polls").doc(pollId).get());
  await assertFails(unauthDb.collection("article_polls").doc(pollId).set(basePoll));

  // 2. Non-atomic poll create without matching vote receipt must fail
  await assertFails(aliceDb.collection("article_polls").doc(pollId).set(basePoll));

  // 3. Ballot stuffing on create (totalVotes == 5) must fail even with vote receipt
  const stuffBatch = aliceDb.batch();
  stuffBatch.set(aliceDb.collection("article_polls").doc(pollId), {
    ...basePoll,
    option0Votes: 5,
    totalVotes: 5,
  });
  stuffBatch.set(aliceDb.collection("article_polls").doc(pollId).collection("votes").doc(ALICE_UID), {
    userId: ALICE_UID,
    pollId,
    articleId: "art_world_001",
    optionIndex: 0,
    createdAt: now,
    updatedAt: now,
  });
  await assertFails(stuffBatch.commit());

  // 4. Atomic poll initialization + Alice's first vote succeeds
  const initBatch = aliceDb.batch();
  initBatch.set(aliceDb.collection("article_polls").doc(pollId), basePoll);
  initBatch.set(aliceDb.collection("article_polls").doc(pollId).collection("votes").doc(ALICE_UID), {
    userId: ALICE_UID,
    pollId,
    articleId: "art_world_001",
    optionIndex: 0,
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(initBatch.commit());

  // 5. Bob can read the poll doc, cannot list all polls or read Alice's private vote doc
  await assertSucceeds(bobDb.collection("article_polls").doc(pollId).get());
  await assertFails(bobDb.collection("article_polls").get());
  await assertFails(bobDb.collection("article_polls").doc(pollId).collection("votes").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("article_polls").doc(pollId).collection("votes").get());

  // 6. Bob casts his vote atomically (+1 on option1Votes and totalVotes)
  const bobCastTime = new Date(Date.now() - 2000);
  const bobBatch = bobDb.batch();
  bobBatch.update(bobDb.collection("article_polls").doc(pollId), {
    option1Votes: 1,
    totalVotes: 2,
    updatedAt: bobCastTime,
  });
  bobBatch.set(bobDb.collection("article_polls").doc(pollId).collection("votes").doc(BOB_UID), {
    userId: BOB_UID,
    pollId,
    articleId: "art_world_001",
    optionIndex: 1,
    createdAt: bobCastTime,
    updatedAt: bobCastTime,
  });
  await assertSucceeds(bobBatch.commit());

  // 7. Bob cannot double-vote by writing +10 or bypassing his votes/{bobUid} doc
  await assertFails(
    bobDb.collection("article_polls").doc(pollId).update({
      option1Votes: 10,
      totalVotes: 11,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // 8. Bob switches his vote from option 1 -> option 2 atomically (totalVotes remains 2)
  const switchTime = new Date(Date.now() - 1000);
  const switchBatch = bobDb.batch();
  switchBatch.update(bobDb.collection("article_polls").doc(pollId), {
    option1Votes: 0,
    option2Votes: 1,
    totalVotes: 2,
    updatedAt: switchTime,
  });
  switchBatch.update(bobDb.collection("article_polls").doc(pollId).collection("votes").doc(BOB_UID), {
    optionIndex: 2,
    updatedAt: switchTime,
  });
  await assertSucceeds(switchBatch.commit());

  // 9. Normal users cannot mutate question/options or delete poll
  await assertFails(
    bobDb.collection("article_polls").doc(pollId).update({
      question: "Tampered question",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(aliceDb.collection("article_polls").doc(pollId).delete());
});

test("Encrypted Cloud Vault: encryptedVaultBlob allowed within size caps and rejected when oversized or invalid type", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // 1. UserProfile with E2E encryptedVaultBlob succeeds on create & update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Encrypted Profile",
      preferredCountry: "US",
      languageCode: "en",
      themeMode: "DARK",
      biometricLockEnabled: true,
      severeWeatherAlerts: true,
      breakingNewsAlerts: true,
      dataSaverMode: false,
      temperatureUnit: "C",
      quietHoursStart: 22,
      quietHoursEnd: 7,
      encryptedVaultBlob: "CGCM1:ZmFrZS1lbmNyeXB0ZWQtdmF1bHQtcGF5bG9hZA==",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      encryptedVaultBlob: "CGCM1:dXBkYXRlZC1lbmNyeXB0ZWQtdmF1bHQ=",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Oversized profile vault blob (>8000) and non-string fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      encryptedVaultBlob: "CGCM1:" + "A".repeat(8001),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      encryptedVaultBlob: 12345,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // 2. Encrypted CloudBookmark succeeds within 32000 bytes, rejects oversized
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("bm_enc_1")
      .set({
        userId: ALICE_UID,
        articleId: "bm_enc_1",
        title: "Encrypted Story (US)",
        summary: "AES-256-GCM Encrypted Offline Vault",
        category: "World",
        countryCode: "US",
        sourceName: "Encrypted Vault",
        readOffline: false,
        encryptedVaultBlob: "CGCM1:ZW5jcnlwdGVkLWJvb2ttYXJrLWRhdGE=",
        createdAt: now,
        updatedAt: now,
      })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("bm_enc_too_big")
      .set({
        userId: ALICE_UID,
        articleId: "bm_enc_too_big",
        title: "Encrypted Story (US)",
        summary: "AES-256-GCM Encrypted Offline Vault",
        category: "World",
        countryCode: "US",
        sourceName: "Encrypted Vault",
        encryptedVaultBlob: "CGCM1:" + "B".repeat(32001),
        createdAt: now,
        updatedAt: now,
      })
  );

  // 3. Encrypted SavedLocation succeeds within 4000 bytes, rejects oversized
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("saved_locations")
      .doc("loc_us")
      .set({
        userId: ALICE_UID,
        countryCode: "US",
        countryName: "United States",
        cityName: "Washington, D.C.",
        zoneId: "America/New_York",
        latitude: 38.9072,
        longitude: -77.0369,
        displayOrder: 0,
        encryptedVaultBlob: "CGCM1:ZW5jcnlwdGVkLWxvY2F0aW9u",
        createdAt: now,
        updatedAt: now,
      })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("saved_locations")
      .doc("loc_big")
      .set({
        userId: ALICE_UID,
        countryCode: "US",
        countryName: "United States",
        cityName: "Washington, D.C.",
        zoneId: "America/New_York",
        latitude: 38.9072,
        longitude: -77.0369,
        displayOrder: 0,
        encryptedVaultBlob: "CGCM1:" + "C".repeat(4001),
        createdAt: now,
        updatedAt: now,
      })
  );
});


