const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfilePayload(uid, ts) {
  return {
    userId: uid,
    displayName: "Alex Mercer",
    photoUrl: "https://example.com/avatar.png",
    themeMode: "DARK",
    dynamicColor: true,
    amoledBlack: false,
    defaultQuality: "1080p",
    defaultSpeed: 1.0,
    backgroundPlayback: true,
    autoPip: true,
    captionsEnabled: false,
    sponsorBlockEnabled: true,
    sponsorAction: "AUTO_SKIP",
    introAction: "PROMPT",
    outroAction: "HIGHLIGHT",
    selfPromoAction: "AUTO_SKIP",
    interactionAction: "HIGHLIGHT",
    returnDislikeEnabled: true,
    autoPlayNext: true,
    showShortsTab: true,
    swipeGesturesEnabled: true,
    createdAt: ts,
    updatedAt: ts,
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

test("Unauthenticated users cannot read or write any user collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, past))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("subscriptions").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("watchHistory").get()
  );
});

test("UserProfile: owner can create, read, and partially update settings; cross-user & ghost fields denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, created))
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  // Partial update of theme & SponsorBlock settings
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      amoledBlack: true,
      defaultSpeed: 1.5,
      sponsorAction: "PROMPT",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field ("Shadow Update Test")
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hijack" }));
  await assertFails(aliceDb.collection("users").get());
});

test("Subscriptions: owner CRUD and list succeed; cross-user and mismatched channelId fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("subscriptions").doc("UC_x5XG1OV2P6uZZ5FSM9Ttw").set({
      channelId: "UC_x5XG1OV2P6uZZ5FSM9Ttw",
      channelTitle: "Google for Developers",
      channelHandle: "@GoogleDevelopers",
      avatarUrl: "https://example.com/dev.png",
      subscriberText: "2.4M subscribers",
      subscribedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("subscriptions").get()
  );

  // Mismatched channelId vs doc ID rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("subscriptions").doc("UC_other").set({
      channelId: "UC_wrong",
      channelTitle: "Wrong",
      subscribedAt: past,
    })
  );

  // Cross-user access denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("subscriptions").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("subscriptions").doc("UC_x5XG1OV2P6uZZ5FSM9Ttw").delete()
  );
});

test("WatchHistory: owner create, position update, list, and delete succeed; immutable fields protected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 4000);

  const histRef = aliceDb.collection("users").doc(ALICE_UID).collection("watchHistory").doc("dQw4w9WgXcQ");
  await assertSucceeds(
    histRef.set({
      videoId: "dQw4w9WgXcQ",
      title: "Demo Video",
      channelId: "UC_demo",
      channelName: "Demo Channel",
      thumbnailUrl: "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
      durationText: "3:33",
      durationMs: 213000,
      positionMs: 12000,
      shortVideo: false,
      watchedAt: created,
      createdAt: created,
    })
  );

  await assertSucceeds(
    histRef.update({
      positionMs: 45000,
      watchedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    histRef.update({
      positionMs: -10,
      watchedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("watchHistory").orderBy("watchedAt", "desc").get()
  );

  await assertSucceeds(histRef.delete());
});

test("Playlists & items: owner creates system and custom playlists, adds items; system playlists cannot be deleted", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  const wlRef = aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("watch_later");
  await assertSucceeds(
    wlRef.set({
      title: "Watch Later",
      systemList: true,
      itemCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // System playlist cannot be deleted
  await assertFails(wlRef.delete());

  // Add video item to Watch Later
  const itemRef = wlRef.collection("items").doc("vid_abc123");
  await assertSucceeds(
    itemRef.set({
      videoId: "vid_abc123",
      title: "Saved Video",
      channelId: "UC_test",
      channelName: "Creator",
      thumbnailUrl: "https://i.ytimg.com/vi/vid_abc123/hqdefault.jpg",
      durationText: "10:05",
      durationMs: 605000,
      addedAt: now,
    })
  );

  await assertSucceeds(wlRef.collection("items").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("playlists").doc("watch_later").collection("items").get()
  );

  // Custom playlist can be created and deleted
  const customRef = aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_coding");
  await assertSucceeds(
    customRef.set({
      title: "Android Dev Talks",
      description: "Jetpack Compose & Media3 deep dives",
      systemList: false,
      itemCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(customRef.delete());
});

test("SearchHistory: owner creates, lists, and clears search entries", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 2000);
  const qRef = aliceDb.collection("users").doc(ALICE_UID).collection("searchHistory").doc("q_1");

  await assertSucceeds(
    qRef.set({
      query: "material 3 expressive jetpack compose",
      searchedAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("searchHistory").orderBy("searchedAt", "desc").get()
  );
  await assertSucceeds(qRef.delete());
});
