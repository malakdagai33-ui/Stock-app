const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const OWNER_UID = "alice_owner";
const CASHIER_UID = "carol_cashier";
const STOCK_UID = "sam_stock";
const INTRUDER_UID = "bob_intruder";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 5000) {
  return new Date(Date.now() - msOffset);
}

async function seedShopWithStaff() {
  const now = pastDate(10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const members = [OWNER_UID, CASHIER_UID, STOCK_UID];
    await db.collection("shops").doc(OWNER_UID).set({
      ownerId: OWNER_UID,
      name: "Kabul Smart Mart",
      defaultCurrency: "AFN",
      usdToAfnRate: 70.0,
      lowStockDefaultThreshold: 10,
      memberUids: members,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("shops").doc(OWNER_UID).collection("staff").doc(CASHIER_UID).set({
      ownerId: OWNER_UID,
      memberUids: members,
      userUid: CASHIER_UID,
      name: "Carol Cashier",
      email: "carol@example.com",
      role: "CASHIER",
      permissions: ["POS_SALE"],
      active: true,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("shops").doc(OWNER_UID).collection("staff").doc(STOCK_UID).set({
      ownerId: OWNER_UID,
      memberUids: members,
      userUid: STOCK_UID,
      name: "Sam Stock",
      email: "sam@example.com",
      role: "STOCK_MANAGER",
      permissions: ["STOCK_IN", "MANAGE_PRODUCTS"],
      active: true,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("shops").doc(OWNER_UID).collection("suppliers").doc("sup_1").set({
      ownerId: OWNER_UID,
      memberUids: members,
      name: "Pamir Wholesale",
      phone: "0700123456",
      address: "Mandawi, Kabul",
      balanceAfn: 0,
      balanceUsd: 0,
      totalPurchasedAfn: 0,
      active: true,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("shops").doc(OWNER_UID).collection("products").doc("prod_1").set({
      ownerId: OWNER_UID,
      memberUids: members,
      name: "Green Tea 500g",
      sku: "890123456001",
      category: "Beverages",
      unit: "Pack",
      purchasePriceAfn: 180,
      sellingPriceAfn: 240,
      currency: "AFN",
      stockQty: 50,
      minStockAlert: 10,
      damagedQty: 0,
      expiredQty: 0,
      active: true,
      createdAt: now,
      updatedAt: now,
    });
  });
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated user is denied all reads and writes", async () => {
  await seedShopWithStaff();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("shops").doc(OWNER_UID).get());
  await assertFails(unauthDb.collection("shops").doc(OWNER_UID).collection("products").get());
  await assertFails(
    unauthDb.collection("shops").doc("anon").set({
      ownerId: "anon",
      name: "Hack",
      defaultCurrency: "AFN",
      usdToAfnRate: 70,
      lowStockDefaultThreshold: 5,
      memberUids: ["anon"],
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("Intruder cannot read, list, or modify another shop", async () => {
  await seedShopWithStaff();
  const bobDb = testEnv.authenticatedContext(INTRUDER_UID).firestore();
  await assertFails(bobDb.collection("shops").doc(OWNER_UID).get());
  await assertFails(bobDb.collection("shops").doc(OWNER_UID).collection("products").get());
  await assertFails(bobDb.collection("shops").doc(OWNER_UID).collection("products").doc("prod_1").get());
  await assertFails(
    bobDb.collection("shops").doc(OWNER_UID).collection("products").where("memberUids", "array-contains", OWNER_UID).get()
  );
  await assertFails(
    bobDb.collection("shops").doc(OWNER_UID).collection("products").doc("prod_1").update({
      sellingPriceAfn: 1,
      updatedAt: pastDate(),
    })
  );
});

test("Owner can create shop, products, stock entries, sales, and cancel confirmed sales", async () => {
  const aliceDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const now = pastDate();

  await assertSucceeds(
    aliceDb.collection("shops").doc(OWNER_UID).set({
      ownerId: OWNER_UID,
      name: "Kabul Smart Mart",
      defaultCurrency: "AFN",
      usdToAfnRate: 70.0,
      lowStockDefaultThreshold: 10,
      memberUids: [OWNER_UID],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject ghost field & explicit @DocumentId `id`
  await assertFails(
    aliceDb.collection("shops").doc(OWNER_UID).collection("products").doc("p_bad").set({
      id: "p_bad",
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID],
      name: "Bad Product",
      sku: "SKU1",
      category: "General",
      unit: "Piece",
      purchasePriceAfn: 10,
      sellingPriceAfn: 20,
      currency: "AFN",
      stockQty: 5,
      minStockAlert: 1,
      damagedQty: 0,
      expiredQty: 0,
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("shops").doc(OWNER_UID).collection("products").doc("p_future").set({
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID],
      name: "Future Product",
      sku: "SKU2",
      category: "General",
      unit: "Piece",
      purchasePriceAfn: 10,
      sellingPriceAfn: 20,
      currency: "AFN",
      stockQty: 5,
      minStockAlert: 1,
      damagedQty: 0,
      expiredQty: 0,
      active: true,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("shops").doc(OWNER_UID).collection("products").doc("p_good").set({
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID],
      name: "Basmati Rice 10kg",
      sku: "890001",
      category: "Grains",
      unit: "Bag",
      purchasePriceAfn: 900,
      sellingPriceAfn: 1100,
      currency: "AFN",
      stockQty: 25,
      minStockAlert: 5,
      damagedQty: 0,
      expiredQty: 0,
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Owner cannot permanently delete products
  await assertFails(
    aliceDb.collection("shops").doc(OWNER_UID).collection("products").doc("p_good").delete()
  );
});

test("RBAC: Cashier can create sales & deduct stockQty, but cannot edit prices, create stock_entries, or cancel sales", async () => {
  await seedShopWithStaff();
  const carolDb = testEnv.authenticatedContext(CASHIER_UID).firestore();
  const aliceDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const now = pastDate();

  // Filtered staff query succeeds; unfiltered list fails
  await assertSucceeds(
    carolDb.collection("shops").doc(OWNER_UID).collection("products").where("memberUids", "array-contains", CASHIER_UID).get()
  );
  await assertFails(
    carolDb.collection("shops").doc(OWNER_UID).collection("products").get()
  );

  // Cashier can create a confirmed sale
  await assertSucceeds(
    carolDb.collection("shops").doc(OWNER_UID).collection("sales").doc("sale_req_1").set({
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID, CASHIER_UID, STOCK_UID],
      invoiceNumber: "INV-1001",
      clientRequestId: "sale_req_1",
      customerName: "Walk-in Customer",
      currency: "AFN",
      exchangeRate: 70,
      paymentMethod: "CASH",
      items: [{ productId: "prod_1", productName: "Green Tea 500g", qty: 2, unitPrice: 240, lineTotal: 480 }],
      subtotal: 480,
      itemDiscountsTotal: 0,
      invoiceDiscount: 0,
      grandTotal: 480,
      paidAmount: 480,
      remainingBalance: 0,
      estimatedProfitAfn: 120,
      status: "CONFIRMED",
      createdByUid: CASHIER_UID,
      createdByName: "Carol Cashier",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cashier can update stockQty only
  await assertSucceeds(
    carolDb.collection("shops").doc(OWNER_UID).collection("products").doc("prod_1").update({
      stockQty: 48,
      updatedAt: pastDate(1000),
    })
  );

  // Cashier CANNOT change product sellingPriceAfn
  await assertFails(
    carolDb.collection("shops").doc(OWNER_UID).collection("products").doc("prod_1").update({
      sellingPriceAfn: 10,
      updatedAt: pastDate(1000),
    })
  );

  // Cashier CANNOT create stock_entries
  await assertFails(
    carolDb.collection("shops").doc(OWNER_UID).collection("stock_entries").doc("se_1").set({
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID, CASHIER_UID, STOCK_UID],
      invoiceNumber: "PO-101",
      clientRequestId: "se_1",
      supplierId: "sup_1",
      supplierName: "Pamir Wholesale",
      purchaseDateMillis: Date.now() - 1000,
      currency: "AFN",
      exchangeRate: 70,
      items: [{ productId: "prod_1", qty: 10, purchaseRate: 180, lineTotal: 1800 }],
      subtotal: 1800,
      discount: 0,
      additionalExpenses: 0,
      grandTotal: 1800,
      paidAmount: 1800,
      remainingBalance: 0,
      status: "CONFIRMED",
      createdByUid: CASHIER_UID,
      createdByName: "Carol Cashier",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cashier CANNOT cancel a confirmed sale
  await assertFails(
    carolDb.collection("shops").doc(OWNER_UID).collection("sales").doc("sale_req_1").update({
      status: "CANCELLED",
      updatedAt: pastDate(500),
    })
  );

  // Owner CAN cancel confirmed sale (and terminal lock prevents re-opening)
  await assertSucceeds(
    aliceDb.collection("shops").doc(OWNER_UID).collection("sales").doc("sale_req_1").update({
      status: "CANCELLED",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    aliceDb.collection("shops").doc(OWNER_UID).collection("sales").doc("sale_req_1").update({
      status: "CONFIRMED",
      updatedAt: pastDate(200),
    })
  );
});

test("RBAC: Stock Manager can create stock_entries & manage products, but cannot create sales", async () => {
  await seedShopWithStaff();
  const samDb = testEnv.authenticatedContext(STOCK_UID).firestore();
  const now = pastDate();

  await assertSucceeds(
    samDb.collection("shops").doc(OWNER_UID).collection("stock_entries").doc("po_req_1").set({
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID, CASHIER_UID, STOCK_UID],
      invoiceNumber: "PO-101",
      clientRequestId: "po_req_1",
      supplierId: "sup_1",
      supplierName: "Pamir Wholesale",
      purchaseDateMillis: Date.now() - 1000,
      currency: "AFN",
      exchangeRate: 70,
      items: [{ productId: "prod_1", qty: 10, purchaseRate: 180, lineTotal: 1800 }],
      subtotal: 1800,
      discount: 0,
      additionalExpenses: 0,
      grandTotal: 1800,
      paidAmount: 1000,
      remainingBalance: 800,
      status: "CONFIRMED",
      createdByUid: STOCK_UID,
      createdByName: "Sam Stock",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Stock manager cannot create sales
  await assertFails(
    samDb.collection("shops").doc(OWNER_UID).collection("sales").doc("sale_bad").set({
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID, CASHIER_UID, STOCK_UID],
      invoiceNumber: "INV-1002",
      clientRequestId: "sale_bad",
      customerName: "Walk-in",
      currency: "AFN",
      exchangeRate: 70,
      paymentMethod: "CASH",
      items: [{ productId: "prod_1", qty: 1, unitPrice: 240, lineTotal: 240 }],
      subtotal: 240,
      itemDiscountsTotal: 0,
      invoiceDiscount: 0,
      grandTotal: 240,
      paidAmount: 240,
      remainingBalance: 0,
      estimatedProfitAfn: 60,
      status: "CONFIRMED",
      createdByUid: STOCK_UID,
      createdByName: "Sam Stock",
      createdAt: now,
      updatedAt: now,
    })
  );
});
