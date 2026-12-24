const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_123";
const BOB_UID = "bob_user_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

function validConfig(uid, ts) {
  return {
    userId: uid,
    email: "alice@example.com",
    displayName: "Alice",
    webhookUrl: "https://example.com/api/call-recordings",
    webhookAuthToken: "secret-token-123",
    autoRecordCalls: true,
    autoUploadToWebsite: true,
    audioQuality: "HIGH",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validRecording(uid, ts) {
  return {
    userId: uid,
    phoneNumber: "+8801712345678",
    contactName: "Rahim Bhai",
    callDirection: "OUTGOING",
    durationSeconds: 42,
    fileSizeBytes: 245760,
    localFilePath: "/data/user/0/com.aistudio.callsync.qwmzpt/files/recordings/call_1.m4a",
    fileName: "call_20261207_125000.m4a",
    notes: "Client follow-up call",
    uploadStatus: "PENDING",
    webhookEndpoint: "https://example.com/api/call-recordings",
    httpResponseCode: 0,
    serverResponse: "",
    uploadedAtEpochMs: 0,
    deviceId: "550e8400-e29b-41d4-a716-446655440000",
    deviceName: "Samsung S23",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validDevice(uid, deviceId, ts) {
  return {
    userId: uid,
    deviceId,
    deviceName: "Office Phone",
    deviceModel: "Samsung SM-S918B",
    osVersion: "Android 15",
    platform: "ANDROID",
    autoRecordEnabled: true,
    active: true,
    createdAt: ts,
    lastSeenAt: ts,
    updatedAt: ts,
  };
}

function validWebhookLog(uid, ts) {
  return {
    userId: uid,
    recordingId: "rec_001",
    fileName: "call_20261207_125000.m4a",
    targetUrl: "https://example.com/api/call-recordings",
    httpStatus: 200,
    success: true,
    responseMessage: "OK",
    durationMs: 312,
    createdAt: ts,
  };
}

test("Unauthenticated user cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validConfig(ALICE_UID, ts)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("recordings").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("recordings").doc("rec_1").set(validRecording(ALICE_UID, ts))
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("upload_logs").get());
});

test("UserConfig create, update, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validConfig(ALICE_UID, ts)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  // Partial update of webhook settings
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      webhookUrl: "https://mysite.org/webhook",
      autoUploadToWebsite: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Remote folder sync request & phone feedback status update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      remoteSyncNonce: 1765400000000,
      remoteSyncStatus: "REQUESTED",
      updatedAt: new Date(Date.now() - 900),
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      remoteSyncFolderLabel: "Music/Recordings",
      remoteSyncStatus: "সম্পন্ন: ৪টি রেকর্ডিং সিঙ্ক হয়েছে",
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Reject negative remoteSyncNonce
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      remoteSyncNonce: -5,
      updatedAt: new Date(Date.now() - 700),
    })
  );

  // Save & clear recent search queries and saved quick-filter tags
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      savedSearches: ["Rahim", "01712"],
      savedTags: ["গুরুত্বপূর্ণ", "ক্লায়েন্ট"],
      updatedAt: new Date(Date.now() - 650),
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      savedSearches: [],
      updatedAt: new Date(Date.now() - 620),
    })
  );

  // Reject non-list or > 15 savedSearches
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      savedSearches: "Rahim",
      updatedAt: new Date(Date.now() - 600),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      savedSearches: Array.from({ length: 16 }, (_, i) => `q_${i}`),
      updatedAt: new Date(Date.now() - 580),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field on create
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      ...validConfig(BOB_UID, ts),
      isAdmin: true,
    })
  );

  // Cross-user read/write blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ webhookUrl: "https://evil.com" }));
});

test("CallRecording CRUD, action-based partial updates, and validation parity", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 10000);

  const recRef = aliceDb.collection("users").doc(ALICE_UID).collection("recordings").doc("rec_001");
  await assertSucceeds(recRef.set(validRecording(ALICE_UID, ts)));

  // List subcollection succeeds for owner
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("recordings").get());

  // Action 1: Edit contactName, notes, and custom tags
  await assertSucceeds(
    recRef.update({
      contactName: "Karim Enterprise",
      notes: "Confirmed order delivery",
      tags: ["গুরুত্বপূর্ণ", "follow-up"],
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Partial tags-only batch update & clearing notes/tags persist properly
  await assertSucceeds(
    recRef.update({
      tags: ["জরুরি", "ক্লায়েন্ট"],
      updatedAt: new Date(Date.now() - 1800),
    })
  );
  await assertSucceeds(
    recRef.update({
      notes: "",
      tags: [],
      updatedAt: new Date(Date.now() - 1600),
    })
  );

  // Reject > 10 tags or non-list tags
  await assertFails(
    recRef.update({
      tags: ["1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11"],
      updatedAt: new Date(Date.now() - 1500),
    })
  );
  await assertFails(
    recRef.update({
      tags: "not-a-list",
      updatedAt: new Date(Date.now() - 1500),
    })
  );

  // Action 2: Update website upload status
  await assertSucceeds(
    recRef.update({
      uploadStatus: "UPLOADED",
      webhookEndpoint: "https://example.com/api/call-recordings",
      httpResponseCode: 201,
      serverResponse: "{\"status\":\"saved\"}",
      uploadedAtEpochMs: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject mixing Action 1 and Action 2 or mutating immutable phoneNumber/createdAt
  await assertFails(
    recRef.update({
      phoneNumber: "01999999999",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject @DocumentId 'id' inside payload
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("recordings").doc("rec_002").set({
      ...validRecording(ALICE_UID, ts),
      id: "rec_002",
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("recordings").doc("rec_003").set(
      validRecording(ALICE_UID, new Date(Date.now() + 60000))
    )
  );

  // Reject cross-user access
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("recordings").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("recordings").doc("rec_001").delete());

  // Owner delete succeeds
  await assertSucceeds(recRef.delete());
});

test("WebhookLog create, immutable update rejection, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 4000);

  const logRef = aliceDb.collection("users").doc(ALICE_UID).collection("upload_logs").doc("log_001");
  await assertSucceeds(logRef.set(validWebhookLog(ALICE_UID, ts)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("upload_logs").get());

  // Updates are forbidden on audit logs
  await assertFails(logRef.update({ httpStatus: 500 }));

  // Cross-user list blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("upload_logs").get());
});

test("Audio chunks sync and Action 3 audioUrl/audioChunkCount updates", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 4000);

  const recRef = aliceDb.collection("users").doc(ALICE_UID).collection("recordings").doc("rec_audio_1");
  await assertSucceeds(recRef.set(validRecording(ALICE_UID, ts)));

  const chunkRef = recRef.collection("audio_chunks").doc("chunk_0");
  await assertSucceeds(
    chunkRef.set({
      userId: ALICE_UID,
      recordingId: "rec_audio_1",
      chunkIndex: 0,
      totalChunks: 1,
      dataBase64: "AAAAFGZ0eXBtcDQy",
      mimeType: "audio/mp4",
      createdAt: ts,
    })
  );

  // Action 3: Update audioChunkCount / audioUrl
  await assertSucceeds(
    recRef.update({
      audioChunkCount: 1,
      audioMimeType: "audio/mp4",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user chunk read/write blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("recordings").doc("rec_audio_1").collection("audio_chunks").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("recordings").doc("rec_audio_1").collection("audio_chunks").doc("chunk_1").set({
      userId: BOB_UID,
      recordingId: "rec_audio_1",
      chunkIndex: 1,
      totalChunks: 2,
      dataBase64: "AAAA",
      mimeType: "audio/mp4",
      createdAt: ts,
    })
  );
});

test("Multi-device registry CRUD, rename, heartbeat update, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);
  const devId = "dev_android_550e8400";
  const devRef = aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc(devId);

  await assertSucceeds(devRef.set(validDevice(ALICE_UID, devId, ts)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("devices").get());

  // Rename device
  await assertSucceeds(
    devRef.update({
      deviceName: "অফিস ফোন",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Heartbeat / autoRecordEnabled / per-device folder sync update
  await assertSucceeds(
    devRef.update({
      autoRecordEnabled: false,
      folderLabel: "Music/Recordings",
      remoteSyncNonce: 1765400001234,
      remoteSyncStatus: "৩টি ব্যাকআপ অপেক্ষমাণ",
      pendingBackupCount: 3,
      lastSeenAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject negative pendingBackupCount or remoteSyncNonce
  await assertFails(
    devRef.update({
      pendingBackupCount: -1,
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Reject mismatched deviceId, invalid platform, or immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc("other_id").set(
      validDevice(ALICE_UID, devId, ts)
    )
  );
  await assertFails(
    devRef.update({
      platform: "IOS_FAKE",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    devRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user access blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("devices").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("devices").doc(devId).delete());

  // Owner delete succeeds
  await assertSucceeds(devRef.delete());
});

test("SyncBatchNotification create, validation, immutable update rejection, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 3000);
  const batchId = "batch_20261211_001";
  const batchRef = aliceDb.collection("users").doc(ALICE_UID).collection("sync_batches").doc(batchId);

  const validBatchPayload = {
    userId: ALICE_UID,
    batchId,
    sourceDeviceId: "dev_android_1",
    sourceDeviceName: "Samsung S23",
    recordingIds: ["rec_001", "rec_002", "rec_003"],
    recordingCount: 3,
    totalDurationSeconds: 185,
    latestCallerLabel: "Karim Enterprise",
    viaWebhook: true,
    targetDeviceCount: 4,
    isTest: false,
    createdAt: ts,
  };

  await assertSucceeds(batchRef.set(validBatchPayload));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("sync_batches").get());

  // Immutable: updates rejected
  await assertFails(batchRef.update({ recordingCount: 5 }));

  // Reject mismatched batchId or empty recordingIds
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("sync_batches").doc("other_batch").set(validBatchPayload)
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("sync_batches").doc("batch_empty").set({
      ...validBatchPayload,
      batchId: "batch_empty",
      recordingIds: [],
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("sync_batches").doc("batch_ghost").set({
      ...validBatchPayload,
      batchId: "batch_ghost",
      extraField: "hack",
    })
  );

  // Cross-user access blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("sync_batches").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("sync_batches").doc(batchId).delete());

  // Owner delete succeeds
  await assertSucceeds(batchRef.delete());
});

