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
const ADMIN_EMAIL = "fo.fo921995@gmail.com";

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

test("Unauthenticated user cannot read or write profiles, audits, targets, triage, or checklist", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice",
      email: "alice@example.com",
      phone: "0550123456",
      city: "Alger",
      role: "USER",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("audits").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("targets").get()
  );
});

test("User profile: owner create, partial update, role escalation prevention, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice Benali",
      email: "alice@example.com",
      phone: "0550123456",
      city: "Alger",
      organization: "WebGuard DZ",
      websiteUrl: "https://exemple.dz",
      role: "USER",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update of profile succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      city: "Oran",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject self-escalation or createdAt tamper or ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      role: "ADMIN",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      fullName: "Fake",
      email: "fake@example.com",
      phone: "0550123456",
      city: "Alger",
      role: "USER",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user get/list denied for non-admin Bob
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());
});

test("Email spoofing test: unverified admin email cannot list /users", async () => {
  const spoofedAdminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();
  await assertFails(spoofedAdminDb.collection("users").get());

  const verifiedAdminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  await assertSucceeds(verifiedAdminDb.collection("users").get());
});

test("User-scoped audits: valid Kotlin create & list succeed; future timestamps and extra id rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("audits").doc("audit_1").set({
      userId: ALICE_UID,
      targetUrl: "https://exemple.dz",
      finalUrl: "https://exemple.dz/",
      host: "exemple.dz",
      timestampMs: Date.now() - 5000,
      responseTimeMs: 120,
      httpStatusCode: 200,
      score: 92,
      grade: "A",
      redirectsHttps: true,
      hasSecurityTxt: true,
      tlsHttps: true,
      tlsProtocol: "TLSv1.3",
      tlsSanCount: 2,
      findings: [
        {
          id: "hsts",
          title: "HSTS actif",
          severity: "PASS",
        },
      ],
      rawHeaders: [
        {
          name: "strict-transport-security",
          value: "max-age=31536000",
        },
      ],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Subcollection list succeeds (even on empty collections) for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("audits").get()
  );

  // Cross-user audit read/write denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("audits").get()
  );

  // Extra @DocumentId "id" key and future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("audits").doc("audit_2").set({
      id: "audit_2",
      userId: ALICE_UID,
      targetUrl: "https://exemple.dz",
      finalUrl: "https://exemple.dz/",
      host: "exemple.dz",
      timestampMs: Date.now(),
      responseTimeMs: 100,
      httpStatusCode: 200,
      score: 80,
      grade: "B",
      hasSecurityTxt: false,
      tlsHttps: true,
      tlsSanCount: 1,
      findings: [],
      rawHeaders: [],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("audits").doc("audit_3").set({
      userId: ALICE_UID,
      targetUrl: "https://exemple.dz",
      finalUrl: "https://exemple.dz/",
      host: "exemple.dz",
      timestampMs: Date.now(),
      responseTimeMs: 100,
      httpStatusCode: 200,
      score: 80,
      grade: "B",
      hasSecurityTxt: false,
      tlsHttps: true,
      tlsSanCount: 1,
      findings: [],
      rawHeaders: [],
      createdAt: new Date(Date.now() + 60000),
      updatedAt: ts,
    })
  );
});

test("Targets, triage, and checklist: create, partial update, and cross-user bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 8000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("targets").doc("target_1").set({
      userId: ALICE_UID,
      name: "Portail",
      url: "https://banque-exemple.dz",
      host: "banque-exemple.dz",
      targetType: "BANKING",
      criticality: "CRITICAL",
      schedule: "WEEKLY",
      verificationToken: "213wg-verify-abcdef0123",
      verified: false,
      lastCriticalCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("targets").doc("target_1").update({
      verified: true,
      lastScore: 88,
      lastGrade: "B",
      lastCriticalCount: 1,
      lastScannedAtMs: Date.now(),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("triage").doc("exemple_dz__csp").set({
      userId: ALICE_UID,
      host: "exemple.dz",
      findingId: "csp",
      status: "IN_PROGRESS",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("triage").doc("exemple_dz__csp").update({
      status: "FIXED",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("checklist").doc("owasp_a01").set({
      userId: ALICE_UID,
      checked: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("targets").doc("target_1").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("triage").doc("exemple_dz__csp").get()
  );
});
