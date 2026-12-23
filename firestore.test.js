const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_1";
const BOB_UID = "bob_uid_2";
const EVE_UID = "eve_uid_3";
const ADMIN_UID = "admin_uid_0";
const ADMIN_EMAIL = "ayushyadav87578608@gmail.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const pastDate = () => new Date(Date.now() - 2000);
const futureDate = () => new Date(Date.now() + 60000);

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("public_profiles").where("accountStatus", "==", "ACTIVE").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("chats").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(unauthDb.collection("calls").where("participantUids", "array-contains", ALICE_UID).get());
});

test("Public profile and private PII isolation works with anti-escalation checks", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate();

  // Alice creates public profile
  await assertSucceeds(
    aliceDb.collection("public_profiles").doc(ALICE_UID).set({
      userId: ALICE_UID,
      username: "alice_priv",
      displayName: "Alice",
      identityPublicKeyB64: "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
      signingPublicKeyB64: "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=",
      safetyKeyFingerprint: "1234567890ABCDEF",
      showOnlineStatus: true,
      showLastSeen: true,
      onlineStatus: "ONLINE",
      accountStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice creates private PII user document
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      hideNotificationPreviews: false,
      disappearingDefaultSeconds: 0,
      accountStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob can discover Alice's active public profile via filtered query (no PII!)
  await assertSucceeds(
    bobDb.collection("public_profiles").where("accountStatus", "==", "ACTIVE").get()
  );

  // Bob CANNOT read Alice's private PII doc or list /users
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());

  // Alice CANNOT suspend or un-suspend herself (accountStatus escalation blocked)
  await assertFails(
    aliceDb.collection("public_profiles").doc(ALICE_UID).update({
      accountStatus: "SUSPENDED",
      updatedAt: pastDate(),
    })
  );

  // Shadow update with ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(),
    })
  );
});

test("E2EE chat, messages, media, and admin zero-plaintext isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const spoofedAdminDb = testEnv.authenticatedContext(EVE_UID, {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();

  const now = pastDate();
  const chatId = "chat_alice_bob";

  // Alice creates direct chat with Bob
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).set({
      chatType: "DIRECT",
      title: "",
      memberUids: [ALICE_UID, BOB_UID],
      adminUids: [ALICE_UID, BOB_UID],
      onlyAdminsCanSend: false,
      onlyAdminsCanAddMembers: false,
      disappearingSeconds: 0,
      keyVersion: 1,
      pinnedByUids: [],
      archivedByUids: [],
      typingUids: [],
      status: "ACTIVE",
      createdBy: ALICE_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice sends an encrypted message
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").set({
      chatId,
      senderId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      messageType: "TEXT",
      ciphertextB64: "dGhpcyBpcyBhIHJlYWwgY2lwaGVydGV4dA==",
      ivB64: "MTIzNDU2Nzg5MDEy",
      ephemeralPubKeyB64: "CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC=",
      senderSignatureB64: "DDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDD=",
      aad: `${chatId}|${ALICE_UID}|msg_1|1`,
      keyVersion: 1,
      forwardedFrom: false,
      edited: false,
      deletedForEveryone: false,
      deletedForUids: [],
      readByUids: [ALICE_UID],
      reactions: {},
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob can query chat messages using memberUids filter
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("messages")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Bob can mark message as read
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").update({
      readByUids: [ALICE_UID, BOB_UID],
      updatedAt: pastDate(),
    })
  );

  // Eve (non-member) CANNOT read chat or messages
  await assertFails(eveDb.collection("chats").doc(chatId).get());
  await assertFails(eveDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").get());

  // CRITICAL: Even verified Admin CANNOT read private messages or media!
  await assertFails(adminDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").get());
  await assertFails(
    adminDb.collection("chats").doc(chatId).collection("messages")
      .where("memberUids", "array-contains", ALICE_UID)
      .get()
  );

  // Spoofed unverified email CANNOT access admin /users list
  await assertFails(spoofedAdminDb.collection("users").get());
  // Verified admin CAN list /users for statistics
  await assertSucceeds(adminDb.collection("users").get());
});

test("WebRTC calls enforce participant isolation and terminal state locking", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const now = pastDate();

  await assertSucceeds(
    aliceDb.collection("calls").doc("call_1").set({
      callerId: ALICE_UID,
      calleeId: BOB_UID,
      participantUids: [ALICE_UID, BOB_UID],
      callType: "VIDEO",
      status: "RINGING",
      encryptedOfferSdp: "ZW5jcnlwdGVkX29mZmVyX3NkcA==",
      offerIvB64: "MTIzNDU2Nzg5MDEy",
      ephemeralPubKeyB64: "EEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEE=",
      durationSeconds: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob answers -> ACTIVE -> ENDED
  await assertSucceeds(
    bobDb.collection("calls").doc("call_1").update({
      status: "ACTIVE",
      encryptedAnswerSdp: "ZW5jcnlwdGVkX2Fuc3dlcl9zZHA=",
      answerIvB64: "MTIzNDU2Nzg5MDEy",
      updatedAt: pastDate(),
    })
  );
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_1").update({
      status: "ENDED",
      durationSeconds: 42,
      endedAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // Terminal state lock: cannot reopen ENDED call
  await assertFails(
    bobDb.collection("calls").doc("call_1").update({
      status: "ACTIVE",
      updatedAt: pastDate(),
    })
  );

  // Eve cannot view call
  await assertFails(eveDb.collection("calls").doc("call_1").get());

  // Tampered future timestamp rejected
  await assertFails(
    aliceDb.collection("calls").doc("call_future").set({
      callerId: ALICE_UID,
      calleeId: BOB_UID,
      participantUids: [ALICE_UID, BOB_UID],
      callType: "VOICE",
      status: "RINGING",
      durationSeconds: 0,
      createdAt: futureDate(),
      updatedAt: futureDate(),
    })
  );
});
