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

function pastTime(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

test("Unauthenticated user: cannot read or write user profiles or expenses", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .set({
        userId: ALICE_UID,
        displayName: "Alice",
        monthlyBudgetCents: 250000,
        currencyCode: "USD",
        createdAt: pastTime(),
        updatedAt: pastTime(),
      })
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("expenses").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_1")
      .set({
        userId: ALICE_UID,
        title: "Coffee",
        amountCents: 450,
        category: "DINING",
        paymentMethod: "CARD",
        incurredAtMillis: Date.now() - 1000,
        recurring: false,
        createdAt: pastTime(),
        updatedAt: pastTime(),
      })
  );
});

test("UserProfile: owner can create and partially update; cross-user and invalid payloads rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTime(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      monthlyBudgetCents: 250000,
      currencyCode: "USD",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update of budget & currency (including AED)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      monthlyBudgetCents: 300000,
      currencyCode: "AED",
      updatedAt: pastTime(1000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: pastTime(500),
      updatedAt: pastTime(500),
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastTime(500),
    })
  );

  // Reject unsupported currency
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      currencyCode: "XYZ",
      updatedAt: pastTime(500),
    })
  );

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      monthlyBudgetCents: 100,
      updatedAt: pastTime(500),
    })
  );
});

test("Expense: owner can list empty/populated subcollection, create with/without note, update, and delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTime(10000);

  // Empty list query must succeed (no existing() inspection in allow list)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").get()
  );

  // Create without optional note (mirrors Kotlin .filterValues { it != null })
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_1")
      .set({
        userId: ALICE_UID,
        title: "Matcha Latte",
        amountCents: 650,
        category: "DINING",
        paymentMethod: "CARD",
        incurredAtMillis: Date.now() - 2000,
        recurring: false,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Create with optional note
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_2")
      .set({
        userId: ALICE_UID,
        title: "Whole Foods",
        amountCents: 8420,
        category: "GROCERIES",
        paymentMethod: "DIGITAL",
        note: "Weekly produce & pantry",
        incurredAtMillis: Date.now() - 1000,
        recurring: false,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Partial update on exp_1
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_1")
      .update({
        title: "Iced Matcha",
        amountCents: 725,
        note: "Oat milk",
        updatedAt: pastTime(1000),
      })
  );

  // List populated collection
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").get()
  );

  // Delete expense
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_2")
      .delete()
  );

  // Cross-user access denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("expenses").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_1")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_1")
      .delete()
  );
});

test("Expense: rejects @DocumentId id field, invalid amounts, oversized strings, future timestamps, and immutable mutations", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastTime(10000);

  // Reject explicit `id` field
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_bad_id")
      .set({
        id: "exp_bad_id",
        userId: ALICE_UID,
        title: "Lunch",
        amountCents: 1500,
        category: "DINING",
        paymentMethod: "CARD",
        incurredAtMillis: Date.now() - 1000,
        recurring: false,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Reject zero or negative amount
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_zero")
      .set({
        userId: ALICE_UID,
        title: "Free item",
        amountCents: 0,
        category: "OTHER",
        paymentMethod: "CASH",
        incurredAtMillis: Date.now() - 1000,
        recurring: false,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Reject future server timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_future")
      .set({
        userId: ALICE_UID,
        title: "Future Coffee",
        amountCents: 500,
        category: "DINING",
        paymentMethod: "CARD",
        incurredAtMillis: Date.now() - 1000,
        recurring: false,
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
  );

  // Reject oversized title (>80)
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_long")
      .set({
        userId: ALICE_UID,
        title: "A".repeat(81),
        amountCents: 500,
        category: "DINING",
        paymentMethod: "CARD",
        incurredAtMillis: Date.now() - 1000,
        recurring: false,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Reject invalid category
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_cat")
      .set({
        userId: ALICE_UID,
        title: "Test",
        amountCents: 500,
        category: "CRYPTO",
        paymentMethod: "CARD",
        incurredAtMillis: Date.now() - 1000,
        recurring: false,
        createdAt: created,
        updatedAt: created,
      })
  );
});

test("TodoItem: owner CRUD, completion toggle, cross-user isolation, and validation", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTime(10000);

  // Unauthenticated denied
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("todos").get()
  );

  // Empty list query succeeds for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("todos").get()
  );

  // Create without optional fields
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("todos")
      .doc("todo_1")
      .set({
        userId: ALICE_UID,
        title: "Pay electricity bill",
        completed: false,
        priority: "HIGH",
        category: "HOME",
        createdAt: created,
        updatedAt: created,
      })
  );

  // Create with optional amount, due date, and note
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("todos")
      .doc("todo_2")
      .set({
        userId: ALICE_UID,
        title: "Renew passport",
        completed: false,
        priority: "MEDIUM",
        category: "TRAVEL",
        estimatedAmountCents: 35000,
        dueAtMillis: Date.now() + 86400000,
        note: "Bring two photos",
        createdAt: created,
        updatedAt: created,
      })
  );

  // Toggle completed
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("todos")
      .doc("todo_1")
      .update({
        completed: true,
        updatedAt: pastTime(1000),
      })
  );

  // Reject explicit id field on create
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("todos")
      .doc("todo_bad")
      .set({
        id: "todo_bad",
        userId: ALICE_UID,
        title: "Bad id",
        completed: false,
        priority: "LOW",
        category: "OTHER",
        createdAt: created,
        updatedAt: created,
      })
  );

  // Reject invalid priority
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("todos")
      .doc("todo_bad_prio")
      .set({
        userId: ALICE_UID,
        title: "Bad priority",
        completed: false,
        priority: "URGENT",
        category: "OTHER",
        createdAt: created,
        updatedAt: created,
      })
  );

  // Cross-user isolation
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("todos").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("todos")
      .doc("todo_1")
      .update({ completed: false, updatedAt: pastTime(500) })
  );

  // Delete todo
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("todos")
      .doc("todo_2")
      .delete()
  );
});
