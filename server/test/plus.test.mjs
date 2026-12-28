// Plus must last for the whole month that was paid for. Run with `node --test` (Node 22.13+).
import { test } from "node:test";
import assert from "node:assert/strict";
import { createHmac, generateKeyPairSync, createHash } from "node:crypto";
import { readFileSync, readdirSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import worker from "../src/index.js";

const KEY = "fa_" + "a".repeat(64);
const DAY = 86400;
const now = () => Math.floor(Date.now() / 1000);

/** Cloudflare's D1 calls this server uses, on a fresh in-memory database with every migration. */
function freshDb() {
  const db = new DatabaseSync(":memory:");
  const dir = new URL("../migrations/", import.meta.url);
  for (const f of readdirSync(dir).sort()) db.exec(readFileSync(new URL(f, dir), "utf8"));
  const prepare = (sql, args = []) => ({
    bind: (...a) => prepare(sql, a),
    first: async () => db.prepare(sql).get(...args) ?? null,
    run: async () => db.prepare(sql).run(...args),
  });
  return { prepare, batch: async (list) => { for (const s of list) await s.run(); } };
}

async function setUp(columns) {
  const DB = freshDb();
  const row = { id: "acc", token_hash: createHash("sha256").update(KEY).digest("hex"), created_at: now(), google_hash: "g", ...columns };
  const names = Object.keys(row);
  await DB.prepare(`INSERT INTO accounts (${names}) VALUES (${names.map(() => "?")})`).bind(...Object.values(row)).run();
  return { DB, PLAN_MESSAGES: "1000", PACK_MESSAGES: "500", STRIPE_WEBHOOK_SECRET: "whsec", PACKAGE: "app", PLAY_PLUS_ID: "plus_monthly" };
}

const ctx = { waitUntil() {}, passThroughOnException() {} };
const call = (env, path, init = {}) =>
  worker.fetch(new Request("https://server.example" + path, { ...init, headers: { authorization: "Bearer " + KEY, ...init.headers } }), env, ctx);
const plan = async (env) => (await (await call(env, "/v1/account")).json()).plan;

async function stripeEvent(env, type, object) {
  const body = JSON.stringify({ id: "evt_" + Math.random(), type, data: { object } });
  const t = now();
  const sig = createHmac("sha256", "whsec").update(`${t}.${body}`).digest("hex");
  const res = await call(env, "/stripe/webhook", { method: "POST", body, headers: { "stripe-signature": `t=${t},v1=${sig}` } });
  assert.equal(res.status, 200);
}

const invoice = (reason, end) => ({ customer: "cus", billing_reason: reason, lines: { data: [{ period: { end } }] } });

for (const reason of ["subscription_create", "subscription_cycle"]) {
  test(`Stripe Plus stays on while the renewal is collected (${reason})`, async () => {
    const env = await setUp({ stripe_customer: "cus" });
    await stripeEvent(env, "invoice.paid", invoice(reason, now() - 3600)); // the month ended an hour ago
    assert.equal(await plan(env), "plus");
    await stripeEvent(env, "customer.subscription.deleted", { customer: "cus" });
    assert.equal(await plan(env), "free");
  });
}

test("Stripe Plus ends when no renewal is paid", async () => {
  const env = await setUp({ stripe_customer: "cus" });
  await stripeEvent(env, "invoice.paid", invoice("subscription_cycle", now() - DAY));
  assert.equal(await plan(env), "free");
});

/** Asks the server to check a Play subscription in [state] that ends at [expiry]. */
async function verifyPlay(t, state, expiry) {
  const env = await setUp({});
  const { privateKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });
  env.GOOGLE_PLAY_SA = JSON.stringify({ client_email: "sa@example.com", private_key: privateKey.export({ type: "pkcs8", format: "pem" }) });
  t.mock.method(globalThis, "fetch", async (url) => Response.json(String(url).includes("/token") && !String(url).includes("subscriptionsv2")
    ? { access_token: "t", expires_in: 3600 }
    : { subscriptionState: state, lineItems: [{ productId: "plus_monthly", expiryTime: new Date(expiry * 1000).toISOString() }] }));
  const res = await call(env, "/v1/play/verify", {
    method: "POST", body: JSON.stringify({ token: "play-purchase-token", product: "plus_monthly", kind: "subs" }),
  });
  return { status: res.status, plan: await plan(env) };
}

test("a cancelled Play subscription keeps Plus until the paid month ends", async (t) => {
  assert.deepEqual(await verifyPlay(t, "SUBSCRIPTION_STATE_CANCELED", now() + 10 * DAY), { status: 200, plan: "plus" });
});

test("an ended Play subscription gives no Plus", async (t) => {
  assert.deepEqual(await verifyPlay(t, "SUBSCRIPTION_STATE_EXPIRED", now() - DAY), { status: 402, plan: "free" });
  assert.deepEqual(await verifyPlay(t, "SUBSCRIPTION_STATE_CANCELED", now() - DAY), { status: 402, plan: "free" });
  assert.deepEqual(await verifyPlay(t, "SUBSCRIPTION_STATE_ON_HOLD", now() + DAY), { status: 402, plan: "free" });
});

for (const [status, left] of [[401, 10], [402, 10], [400, 9]]) {
  test(`an AI message refused upstream with ${status} leaves ${left} of 10`, async (t) => {
    const env = await setUp({ pack_left: 10 });
    Object.assign(env, { COST_CAP_USD: "5", MAX_STEPS: "15", PER_MINUTE: "10", MODEL: "m" });
    t.mock.method(globalThis, "fetch", async () => Response.json({ error: { message: "This request requires more credits" } }, { status }));
    const res = await call(env, "/v1/messages", {
      method: "POST", headers: { "x-request-id": "r1" }, body: JSON.stringify({ messages: [{ role: "user", content: "hi" }] }),
    });
    const { error } = await res.json();
    assert.equal(res.status, status === 400 ? 400 : 503);
    // Our own balance is never the person's problem, so they don't see that text.
    if (status !== 400) assert.doesNotMatch(error.message, /credits/);
    assert.equal((await (await call(env, "/v1/account")).json()).pack_left, left);
  });
}

test("an older subscription ending doesn't switch off the Plus bought after it", async () => {
  const env = await setUp({ stripe_customer: "cus", stripe_subscription: "sub_new", plan: "plus", plan_until: now() + 20 * DAY, monthly_left: 900 });
  await stripeEvent(env, "customer.subscription.deleted", { id: "sub_old", customer: "cus" });
  assert.equal(await plan(env), "plus");
  await stripeEvent(env, "customer.subscription.deleted", { id: "sub_new", customer: "cus" });
  assert.equal(await plan(env), "free");
});

test("buying Plus again first stops a subscription whose renewal failed", async (t) => {
  const env = await setUp({ stripe_customer: "cus", stripe_subscription: "sub_old", plan: "plus", plan_until: now() - DAY });
  Object.assign(env, { STRIPE_SECRET_KEY: "sk", STRIPE_PUBLISHABLE_KEY: "pk", PLAN_PRICE: "price" });
  const calls = [];
  t.mock.method(globalThis, "fetch", async (url, init) => {
    calls.push(`${init.method} ${new URL(url).pathname}`);
    return Response.json({ id: "sub_new", latest_invoice: { confirmation_secret: { client_secret: "cs" } } });
  });
  const res = await call(env, "/v1/stripe/pay", { method: "POST", body: JSON.stringify({ product: "plus" }) });
  assert.equal(res.status, 200);
  assert.deepEqual(calls, ["DELETE /v1/subscriptions/sub_old", "POST /v1/subscriptions"]);
});

for (const [refunded, left] of [["sub_old", "plus"], ["sub_new", "free"], [null, "free"]]) {
  test(`refunding the payment of ${refunded || "an unknown subscription"} leaves the account on ${left}`, async (t) => {
    const env = await setUp({ stripe_customer: "cus", stripe_subscription: "sub_new", plan: "plus", plan_until: now() + 20 * DAY, monthly_left: 900 });
    env.STRIPE_SECRET_KEY = "sk";
    const stopped = [];
    t.mock.method(globalThis, "fetch", async (url, init) => {
      const { pathname, searchParams } = new URL(url);
      if (init.method === "DELETE") stopped.push(pathname.split("/").pop());
      if (pathname.endsWith("/payment_intents/pi")) return Response.json({ id: "pi", customer: "cus", description: "Subscription creation", amount: 499 });
      if (pathname.endsWith("/prices/undefined")) return Response.json({ unit_amount: 299 });
      if (pathname.endsWith("/invoice_payments")) {
        assert.equal(searchParams.get("payment[payment_intent]"), "pi");
        return refunded ? Response.json({ data: [{ invoice: "in" }] }) : Response.json({ error: { message: "no" } }, { status: 400 });
      }
      if (pathname.endsWith("/invoices/in")) return Response.json({ parent: { subscription_details: { subscription: refunded } } });
      return Response.json({});
    });
    await stripeEvent(env, "charge.refunded", { refunded: true, payment_intent: "pi", customer: "cus" });
    assert.equal(await plan(env), left);
    assert.deepEqual(stopped, [refunded || "sub_new"]);
  });
}
