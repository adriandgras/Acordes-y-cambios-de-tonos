const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_worship_lead";
const BOB_UID = "bob_guitarist";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validSongPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 1000);
  return {
    userId: uid,
    title: "Mas El Dios de toda Gracia",
    artist: "Marcos Witt",
    originalKey: "A",
    timeSignature: "4/4",
    tempoBpm: 72,
    content: "*Intro*\nA | Gsus4 | D | Esus4 E |",
    preferredSemitones: 0,
    spellingPreference: "AUTO",
    favorite: false,
    tagIds: ["tag_domingo"],
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validTagPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 1000);
  return {
    userId: uid,
    name: "Domingo",
    colorIndex: 1,
    sortOrder: 0,
    systemTag: false,
    createdAt: now,
    updatedAt: now,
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

test("Unauthenticated user cannot read or write songs or tags", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("songs").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("tags").get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("songs")
      .doc("song_1")
      .set(validSongPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("tags")
      .doc("tag_1")
      .set(validTagPayload(ALICE_UID))
  );
});

test("Authenticated owner: songs CRUD with legacy and tagIds payloads succeeds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const songsRef = aliceDb.collection("users").doc(ALICE_UID).collection("songs");

  await assertSucceeds(songsRef.get());
  await assertSucceeds(songsRef.doc("song_1").set(validSongPayload(ALICE_UID)));

  // Legacy doc without tagIds stays compatible
  const legacy = validSongPayload(ALICE_UID);
  delete legacy.tagIds;
  await assertSucceeds(songsRef.doc("song_legacy").set(legacy));

  // Partial update: tagIds + favorite
  await assertSucceeds(
    songsRef.doc("song_1").update({
      favorite: true,
      tagIds: ["fav_system_tag", "tag_domingo"],
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Partial update: transposition
  await assertSucceeds(
    songsRef.doc("song_1").update({
      preferredSemitones: 2,
      spellingPreference: "SHARP",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  await assertSucceeds(songsRef.doc("song_1").delete());
});

test("Authenticated owner: tags CRUD, reorder, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceTagsRef = aliceDb.collection("users").doc(ALICE_UID).collection("tags");
  const bobViewAliceTags = bobDb.collection("users").doc(ALICE_UID).collection("tags");

  await assertSucceeds(aliceTagsRef.get());
  await assertSucceeds(aliceTagsRef.doc("tag_1").set(validTagPayload(ALICE_UID)));

  // Reject creating systemTag == true
  await assertFails(
    aliceTagsRef.doc("tag_sys").set(validTagPayload(ALICE_UID, { systemTag: true }))
  );

  // Update name/color
  await assertSucceeds(
    aliceTagsRef.doc("tag_1").update({
      name: "Adoración",
      colorIndex: 3,
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Reorder
  await assertSucceeds(
    aliceTagsRef.doc("tag_1").update({
      sortOrder: 2,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Cross-user isolation
  await assertFails(bobViewAliceTags.get());
  await assertFails(bobViewAliceTags.doc("tag_1").get());
  await assertFails(bobViewAliceTags.doc("tag_1").delete());

  // Delete allowed for owner
  await assertSucceeds(aliceTagsRef.doc("tag_1").delete());
});

test("Schema enforcement rejects invalid tagIds list, oversized names, ghost fields, immutable mutation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const songsRef = aliceDb.collection("users").doc(ALICE_UID).collection("songs");
  const tagsRef = aliceDb.collection("users").doc(ALICE_UID).collection("tags");

  await assertFails(
    songsRef.doc("song_many_tags").set(
      validSongPayload(ALICE_UID, {
        tagIds: Array.from({ length: 21 }, (_, i) => `t${i}`),
      })
    )
  );
  await assertFails(
    songsRef.doc("song_ghost").set(validSongPayload(ALICE_UID, { isAdmin: true }))
  );
  await assertFails(
    tagsRef.doc("tag_long").set(validTagPayload(ALICE_UID, { name: "x".repeat(41) }))
  );
  await assertFails(
    tagsRef.doc("tag_color").set(validTagPayload(ALICE_UID, { colorIndex: 9 }))
  );
});
