const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_host_123";
const BOB_UID = "bob_host_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const pastDate = (msAgo = 2000) => new Date(Date.now() - msAgo);

function validSettings(uid = ALICE_UID, ts = pastDate(5000)) {
  return {
    userId: uid,
    displayName: "Alice Host",
    activeSessionTag: "General",
    cooldownMinutes: 2,
    useDarkTheme: true,
    showGrid: true,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validPerson(uid = ALICE_UID, ts = pastDate(5000), overrides = {}) {
  return {
    userId: uid,
    fullName: "Maya Lin",
    label: "Member",
    notes: "Prefers morning session",
    photoBase64: "dGVzdF90aHVtYg==",
    consentRecorded: true,
    appearanceCount: 1,
    firstSeenAt: ts,
    lastSeenAt: ts,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validAppearance(uid = ALICE_UID, personId = "person_1", ts = pastDate(2000), overrides = {}) {
  return {
    userId: uid,
    personId,
    personName: "Maya Lin",
    occurrenceNumber: 1,
    method: "ENROLLMENT",
    confidenceTier: "HIGH",
    confidencePercent: 100,
    sessionTag: "General",
    snapshotBase64: "dGVzdF9zbmFw",
    appearedAt: ts,
    createdAt: ts,
    ...overrides,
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

test("Unauthenticated user cannot read or write any collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("users").doc(ALICE_UID).set(validSettings()));
  await assertFails(db.collection("users").doc(ALICE_UID).collection("people").get());
  await assertFails(
    db.collection("users").doc(ALICE_UID).collection("people").doc("p1").set(validPerson())
  );
  await assertFails(db.collection("users").doc(ALICE_UID).collection("appearances").get());
});

test("Listing root users collection is forbidden even when authenticated", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").get());
});

test("Owner can create and update UserSettings; cross-user and immutable edits fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validSettings(ALICE_UID, created)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  // Partial update mirroring Kotlin saveUserSettings
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      activeSessionTag: "Morning Workshop",
      cooldownMinutes: 5,
      updatedAt: pastDate(1000),
    })
  );

  // Immutable createdAt change rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Ghost field rejected (Shadow Update test)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );

  // Cross-user read/write rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      activeSessionTag: "Hijacked",
      updatedAt: pastDate(500),
    })
  );
});

test("Atomic enrollment batch (Person + Appearance #1) and queries succeed for owner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = pastDate(5000);
  const personRef = aliceDb.collection("users").doc(ALICE_UID).collection("people").doc("person_1");
  const appRef = aliceDb.collection("users").doc(ALICE_UID).collection("appearances").doc("app_1");

  const batch = aliceDb.batch();
  batch.set(personRef, validPerson(ALICE_UID, ts));
  batch.set(appRef, validAppearance(ALICE_UID, "person_1", ts));
  await assertSucceeds(batch.commit());

  // Mirror Kotlin repository subcollection queries
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("people").orderBy("appearanceCount", "desc").get()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("appearances").orderBy("appearedAt", "desc").limit(250).get()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("appearances").where("personId", "==", "person_1").get()
  );
});

test("Person profile edit, +1 increment, and -1 decrement succeed; illegal jumps & @DocumentId id fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = pastDate(10000);
  const personRef = aliceDb.collection("users").doc(ALICE_UID).collection("people").doc("person_1");

  await assertSucceeds(personRef.set(validPerson(ALICE_UID, ts)));

  // Action: edit profile details
  await assertSucceeds(
    personRef.update({
      fullName: "Maya Lin-Chen",
      label: "VIP",
      notes: "Updated note",
      updatedAt: pastDate(4000),
    })
  );

  // Action: +1 appearance log (atomic batch with new appearance doc)
  const batch = aliceDb.batch();
  const app2Ref = aliceDb.collection("users").doc(ALICE_UID).collection("appearances").doc("app_2");
  const now2 = pastDate(2000);
  batch.update(personRef, {
    appearanceCount: 2,
    lastSeenAt: now2,
    updatedAt: now2,
  });
  batch.set(
    app2Ref,
    validAppearance(ALICE_UID, "person_1", now2, {
      personName: "Maya Lin-Chen",
      occurrenceNumber: 2,
      method: "AI_VERIFIED",
      confidenceTier: "HIGH",
      confidencePercent: 94,
      aiSummary: "Matches reference portrait.",
    })
  );
  await assertSucceeds(batch.commit());

  // Illegal +2 jump rejected
  await assertFails(
    personRef.update({
      appearanceCount: 4,
      lastSeenAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  // Action: -1 undo/remove appearance
  await assertSucceeds(
    personRef.update({
      appearanceCount: 1,
      updatedAt: pastDate(1000),
    })
  );

  // Immutable field mutation rejected
  await assertFails(
    personRef.update({
      firstSeenAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // @DocumentId `id` field inside body rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("people").doc("person_bad").set({
      id: "person_bad",
      ...validPerson(ALICE_UID, ts),
    })
  );

  // Oversized fullName and future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("people").doc("person_long").set(
      validPerson(ALICE_UID, ts, { fullName: "A".repeat(61) })
    )
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("people").doc("person_future").set(
      validPerson(ALICE_UID, new Date(Date.now() + 60000))
    )
  );

  // Initial appearanceCount > 1 rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("people").doc("person_cheat").set(
      validPerson(ALICE_UID, ts, { appearanceCount: 5 })
    )
  );

  // ID poisoning rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("people").doc("bad id!").set(validPerson(ALICE_UID, ts))
  );
});

test("Orphaned appearance, invalid enum, and appearance updates are rejected; delete allowed by owner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = pastDate(5000);

  // Orphaned appearance pointing to nonexistent person
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("appearances").doc("orphan_1").set(
      validAppearance(ALICE_UID, "does_not_exist", ts)
    )
  );

  // Seed person
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("people").doc("person_1").set(validPerson(ALICE_UID, ts))
  );

  // Invalid method enum
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("appearances").doc("bad_enum").set(
      validAppearance(ALICE_UID, "person_1", ts, { method: "HACKED" })
    )
  );

  // Invalid confidencePercent
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("appearances").doc("bad_pct").set(
      validAppearance(ALICE_UID, "person_1", ts, { confidencePercent: 101 })
    )
  );

  // Valid appearance
  const appRef = aliceDb.collection("users").doc(ALICE_UID).collection("appearances").doc("app_1");
  await assertSucceeds(appRef.set(validAppearance(ALICE_UID, "person_1", ts)));

  // Immutable appearance update rejected
  await assertFails(appRef.update({ note: "Tampered" }));

  // Owner delete allowed
  await assertSucceeds(appRef.delete());
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's people and appearances", async () => {
  const ts = pastDate(5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.collection("users").doc(ALICE_UID).collection("people").doc("person_1").set(validPerson(ALICE_UID, ts));
    await adminDb.collection("users").doc(ALICE_UID).collection("appearances").doc("app_1").set(validAppearance(ALICE_UID, "person_1", ts));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("people").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("people").doc("person_1").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("people").doc("person_1").update({
      fullName: "Stolen",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("people").doc("person_1").delete());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("appearances").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("appearances").doc("app_1").delete());

  // Spoofed userId inside Bob's own subcollection rejected
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).collection("people").doc("spoof").set(validPerson(ALICE_UID, ts))
  );
});
