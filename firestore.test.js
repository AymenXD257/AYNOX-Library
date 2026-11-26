const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

const serverTimestamp = () => new Date(Date.now() - 2000);

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_aynox_1";
const BOB_UID = "bob_aynox_2";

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

function validProfilePayload(overrides = {}) {
  return {
    displayName: "Aymen",
    preferredLanguage: "ar",
    themeMode: "DARK",
    dailyGoalMinutes: 30,
    dailyGoalPages: 20,
    monthlyGoalBooks: 3,
    cloudSyncEnabled: true,
    updatedAtClient: 1700000000000,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
    ...overrides,
  };
}

function validLibraryBookPayload(overrides = {}) {
  return {
    bookId: "gutendex:1342",
    title: "Pride and Prejudice",
    authors: "Jane Austen",
    language: "en",
    providerId: "gutendex",
    providerName: "Project Gutenberg",
    tier: "FREE",
    format: "EPUB",
    coverUrl: "https://example.org/cover.jpg",
    isFavorite: true,
    inQueue: false,
    readingStatus: "READING_NOW",
    currentChapterIndex: 2,
    currentScrollOffset: 10,
    currentPdfPage: 0,
    totalChaptersOrPages: 61,
    progressPercent: 0.25,
    isRtl: false,
    bookJson: "{\"id\":\"gutendex:1342\"}",
    version: 1,
    updatedAtClient: 1700000000000,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
    ...overrides,
  };
}

test("Unauthenticated user: cannot read or write user library or profile", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("library").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("profile").doc("preferences").set(validProfilePayload())
  );
});

test("Cross-user isolation: Bob cannot read, write, or delete Alice's library books", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("library").doc("gutendex_1342").set(validLibraryBookPayload())
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("library").doc("gutendex_1342").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("library").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("library").doc("gutendex_1342").delete()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("library").doc("bob_inject").set(validLibraryBookPayload())
  );
});

test("Owner can create, update, and list their profile, library, collections, bookmarks, highlights, and study materials", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const aliceRoot = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(aliceRoot.collection("profile").doc("preferences").set(validProfilePayload()));
  await assertSucceeds(
    aliceRoot.collection("library").doc("gutendex_1342").set(validLibraryBookPayload())
  );
  await assertSucceeds(
    aliceRoot.collection("library").doc("gutendex_1342").update({
      progressPercent: 0.5,
      version: 2,
      updatedAtClient: 1700000005000,
      updatedAt: serverTimestamp(),
    })
  );
  await assertSucceeds(aliceRoot.collection("library").get());

  await assertSucceeds(
    aliceRoot.collection("collections").doc("col_1").set({
      name: "University",
      bookIds: ["gutendex:1342"],
      updatedAtClient: 1700000000000,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );

  await assertSucceeds(
    aliceRoot.collection("bookmarks").doc("bm_1").set({
      bookId: "gutendex:1342",
      chapterIndex: 1,
      chapterTitle: "Chapter 1",
      scrollOffset: 0,
      pdfPage: 0,
      snippet: "It is a truth universally acknowledged",
      updatedAtClient: 1700000000000,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );

  await assertSucceeds(
    aliceRoot.collection("highlights").doc("hl_1").set({
      bookId: "gutendex:1342",
      chapterIndex: 1,
      paragraphIndex: 0,
      pdfPage: 0,
      selectedText: "It is a truth universally acknowledged",
      colorKey: "amber",
      note: "Opening line",
      updatedAtClient: 1700000000000,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );

  await assertSucceeds(
    aliceRoot.collection("study_materials").doc("sm_1").set({
      bookId: "gutendex:1342",
      bookTitle: "Pride and Prejudice",
      materialType: "SUMMARY",
      level: "SHORT",
      payloadJson: "{\"summary\":\"Concise summary\"}",
      updatedAtClient: 1700000000000,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );
});

test("Schema validation rejects ghost fields, invalid enums, out-of-range progress, and mutated createdAt", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const aliceRoot = aliceDb.collection("users").doc(ALICE_UID);

  // Ghost field ("id" or unknown field) rejected
  await assertFails(
    aliceRoot.collection("library").doc("bad_ghost").set(
      validLibraryBookPayload({ id: "bad_ghost" })
    )
  );

  // Invalid tier enum rejected
  await assertFails(
    aliceRoot.collection("library").doc("bad_tier").set(
      validLibraryBookPayload({ tier: "VIP_GOLD" })
    )
  );

  // Invalid progressPercent > 1.0 rejected
  await assertFails(
    aliceRoot.collection("library").doc("bad_pct").set(
      validLibraryBookPayload({ progressPercent: 1.5 })
    )
  );

  // Empty highlight selectedText rejected
  await assertFails(
    aliceRoot.collection("highlights").doc("bad_hl").set({
      bookId: "gutendex:1342",
      chapterIndex: 0,
      paragraphIndex: 0,
      pdfPage: 0,
      selectedText: "",
      colorKey: "amber",
      note: "",
      updatedAtClient: 1700000000000,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );

  // Immutable createdAt cannot be modified on update
  await assertSucceeds(aliceRoot.collection("profile").doc("preferences").set(validProfilePayload()));
  await assertFails(
    aliceRoot.collection("profile").doc("preferences").update({
      displayName: "Hacker",
      createdAt: new Date(1000),
      updatedAt: serverTimestamp(),
    })
  );
});
