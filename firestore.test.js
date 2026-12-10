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
const CHARLIE_UID = "charlie_789";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

test("Unauthenticated user: cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("channels").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("channels").doc("ALPHA1").set({
      ownerId: ALICE_UID,
      name: "Unauthorized",
      frequencyLabel: "462.562 MHz",
      channelCode: "ALPHA1",
      memberUids: [ALICE_UID],
      activeSpeakerId: "",
      activeSpeakerName: "",
      activeTransmissionId: "",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("User profile: owner create, update, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      callsign: "ALPHA-1",
      rogerBeepEnabled: true,
      monitorSelfEnabled: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      callsign: "EAGLE-1",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user read/write blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      callsign: "HACKED",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Channels: create, join by code, filtered list, PTT claim/release, and security bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Create channel (owner only, idle floor)
  await assertSucceeds(
    aliceDb.collection("channels").doc("BRAVO7").set({
      ownerId: ALICE_UID,
      name: "Trail Ops",
      frequencyLabel: "462.562 MHz",
      channelCode: "BRAVO7",
      memberUids: [ALICE_UID],
      activeSpeakerId: "",
      activeSpeakerName: "",
      activeTransmissionId: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject extra @DocumentId 'id' field or ghost field
  await assertFails(
    aliceDb.collection("channels").doc("GHOST1").set({
      id: "GHOST1",
      ownerId: ALICE_UID,
      name: "Ghost",
      frequencyLabel: "462.600 MHz",
      channelCode: "GHOST1",
      memberUids: [ALICE_UID],
      activeSpeakerId: "",
      activeSpeakerName: "",
      activeTransmissionId: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Unfiltered channel list fails; filtered memberUids list succeeds
  await assertFails(aliceDb.collection("channels").get());
  await assertSucceeds(aliceDb.collection("channels").where("memberUids", "array-contains", ALICE_UID).get());

  // Bob joins by exact channel code
  await assertSucceeds(
    bobDb.collection("channels").doc("BRAVO7").update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: new Date(Date.now() - 5000),
    })
  );

  // Charlie cannot hijack PTT without being a member
  await assertFails(
    charlieDb.collection("channels").doc("BRAVO7").update({
      activeSpeakerId: CHARLIE_UID,
      activeSpeakerName: "INTRUDER",
      activeTransmissionId: "tx_evil",
      pttStartedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Alice claims PTT floor
  await assertSucceeds(
    aliceDb.collection("channels").doc("BRAVO7").update({
      activeSpeakerId: ALICE_UID,
      activeSpeakerName: "ALPHA-1",
      activeTransmissionId: "tx_001",
      pttStartedAt: new Date(Date.now() - 2000),
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Bob cannot steal active PTT floor while Alice holds it
  await assertFails(
    bobDb.collection("channels").doc("BRAVO7").update({
      activeSpeakerId: BOB_UID,
      activeSpeakerName: "BRAVO-2",
      activeTransmissionId: "tx_002",
      pttStartedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Alice releases PTT floor
  await assertSucceeds(
    aliceDb.collection("channels").doc("BRAVO7").update({
      activeSpeakerId: "",
      activeSpeakerName: "",
      activeTransmissionId: "",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Transmissions & AudioFrames: live streaming, terminal lock, and member-scoped queries", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("channels").doc("ECHO99").set({
      ownerId: ALICE_UID,
      name: "Echo Team",
      frequencyLabel: "467.562 MHz",
      channelCode: "ECHO99",
      memberUids: [ALICE_UID, BOB_UID],
      activeSpeakerId: ALICE_UID,
      activeSpeakerName: "ALPHA-1",
      activeTransmissionId: "tx_100",
      pttStartedAt: now,
      createdAt: now,
      updatedAt: now,
    });
  });

  // Alice starts LIVE transmission
  await assertSucceeds(
    aliceDb.collection("channels").doc("ECHO99").collection("transmissions").doc("tx_100").set({
      channelId: "ECHO99",
      speakerId: ALICE_UID,
      speakerName: "ALPHA-1",
      memberUids: [ALICE_UID, BOB_UID],
      status: "LIVE",
      durationMs: 0,
      frameCount: 0,
      sampleRate: 16000,
      waveform: [],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice streams frame 0
  await assertSucceeds(
    aliceDb.collection("channels").doc("ECHO99").collection("transmissions").doc("tx_100").collection("frames").doc("f_0000").set({
      transmissionId: "tx_100",
      speakerId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      seq: 0,
      encoding: "IMA_ADPCM_16K",
      audioBase64: "AAAA////AAAA",
      rmsLevel: 42,
      createdAt: new Date(Date.now() - 2000),
    })
  );

  // Bob (member) can query transmissions and frames with memberUids filter
  await assertSucceeds(
    bobDb.collection("channels").doc("ECHO99").collection("transmissions")
      .where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertSucceeds(
    bobDb.collection("channels").doc("ECHO99").collection("transmissions").doc("tx_100")
      .collection("frames").where("memberUids", "array-contains", BOB_UID).get()
  );

  // Charlie (non-member) is denied direct get, unfiltered list, and cross-user query
  await assertFails(
    charlieDb.collection("channels").doc("ECHO99").collection("transmissions").doc("tx_100").get()
  );
  await assertFails(
    charlieDb.collection("channels").doc("ECHO99").collection("transmissions").get()
  );
  await assertFails(
    charlieDb.collection("channels").doc("ECHO99").collection("transmissions")
      .where("memberUids", "array-contains", ALICE_UID).get()
  );
  await assertFails(
    charlieDb.collection("channels").doc("ECHO99").collection("transmissions").doc("tx_100")
      .collection("frames").doc("f_0000").get()
  );

  // Alice finalizes transmission -> ENDED
  await assertSucceeds(
    aliceDb.collection("channels").doc("ECHO99").collection("transmissions").doc("tx_100").update({
      status: "ENDED",
      durationMs: 1200,
      frameCount: 1,
      waveform: [42],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal state lock: ENDED transmission cannot be re-opened or edited
  await assertFails(
    aliceDb.collection("channels").doc("ECHO99").collection("transmissions").doc("tx_100").update({
      status: "LIVE",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Frames are immutable
  await assertFails(
    aliceDb.collection("channels").doc("ECHO99").collection("transmissions").doc("tx_100").collection("frames").doc("f_0000").update({
      rmsLevel: 99,
    })
  );
});
