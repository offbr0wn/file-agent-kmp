// File Agent AI relay: sign-up, credits, the AI call and Stripe payments.
// Secrets (set with `wrangler secret put`): OPENROUTER_API_KEY, STRIPE_WEBHOOK_SECRET,
// GOOGLE_PLAY_SA (the Play service account's JSON key, for checking Play purchases).
// Optional: SENTRY_DSN (Sentry crash reports and AI tracing, see "Sentry" below).

import * as Sentry from "@sentry/cloudflare";

// OpenRouter speaks the same Anthropic Messages format the app uses.
const OPENROUTER = "https://openrouter.ai/api/v1/messages";
// DeepSeek V4.1 Flash prices per token (USD), plus OpenRouter's 5.5% credit fee.
// Used for the safety-net cost counter.
const FEE = 1.055;
// Prices in USD per million tokens come from wrangler.toml, so changing the model is one edit.
const prices = (env) => {
  const m = (v, d) => ((Number(v) || d) / 1e6) * FEE;
  const input = m(env.PRICE_IN, 0.10);
  return { input, cached: m(env.PRICE_CACHED, 0.01), write: input * 1.25, output: m(env.PRICE_OUT, 0.50) };
};

/**
 * Marks the parts of a request that repeat on every step (tools, system prompt, the chat so far)
 * so the AI provider can cache them. Cached input costs a tenth of fresh input, and one message
 * can take many steps, so this is the biggest saving. Up to 4 marks are allowed; we use 3.
 */
/** Removes any cache marks the app sent, so ours are the only ones (the limit is 4). */
function stripCacheMarks(b) {
  const clean = (x) => {
    if (!x || typeof x !== "object") return x;
    const { cache_control, ...rest } = x;
    return rest;
  };
  if (Array.isArray(b.tools)) b.tools = b.tools.map(clean);
  if (Array.isArray(b.system)) b.system = b.system.map(clean);
  if (Array.isArray(b.messages)) {
    b.messages = b.messages.map((m) => (Array.isArray(m.content) ? { ...m, content: m.content.map(clean) } : m));
  }
  return b;
}

function addCacheMarks(b) {
  const mark = { type: "ephemeral" };
  if (Array.isArray(b.tools) && b.tools.length) {
    b.tools = b.tools.map((t, i) => (i === b.tools.length - 1 ? { ...t, cache_control: mark } : t));
  }
  if (typeof b.system === "string" && b.system) b.system = [{ type: "text", text: b.system, cache_control: mark }];
  else if (Array.isArray(b.system) && b.system.length) {
    b.system = b.system.map((x, i) => (i === b.system.length - 1 ? { ...x, cache_control: mark } : x));
  }
  const last = Array.isArray(b.messages) ? b.messages[b.messages.length - 1] : null;
  if (last) {
    if (typeof last.content === "string" && last.content) last.content = [{ type: "text", text: last.content, cache_control: mark }];
    else if (Array.isArray(last.content) && last.content.length) {
      last.content = last.content.map((x, i) => (i === last.content.length - 1 ? { ...x, cache_control: mark } : x));
    }
  }
  return b;
}
const MAX_BODY = 6 * 1024 * 1024;

const now = () => Math.floor(Date.now() / 1000);
const monthKey = () => new Date().toISOString().slice(0, 7);
const json = (body, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
const fail = (status, code, message) => json({ type: "error", error: { type: code, message } }, status);

async function sha256(text) {
  const d = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return [...new Uint8Array(d)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function randomHex(bytes) {
  const a = crypto.getRandomValues(new Uint8Array(bytes));
  return [...a].map((b) => b.toString(16).padStart(2, "0")).join("");
}

async function accountFor(req, env) {
  const auth = req.headers.get("authorization") || "";
  const token = (auth.startsWith("Bearer ") ? auth.slice(7) : req.headers.get("x-api-key") || "").trim();
  if (token.length < 40) return null;
  const h = await sha256(token);
  return (await env.DB.prepare("SELECT * FROM accounts WHERE token_hash = ?").bind(h).first()) ||
    (await env.DB.prepare("SELECT a.* FROM tokens t JOIN accounts a ON a.id = t.account_id WHERE t.token_hash = ?").bind(h).first());
}

// ---- sign-up: a private account per install, no email needed -------------------------------
async function register(req, env) {
  const ip = req.headers.get("cf-connecting-ip") || "";
  const ipHash = await sha256("ip:" + ip);
  const recent = await env.DB.prepare("SELECT count(*) AS n FROM accounts WHERE ip_hash = ? AND created_at > ?")
    .bind(ipHash, now() - 3600).first();
  if ((recent?.n || 0) >= 10) return fail(429, "rate_limit_error", "Too many sign-ups. Try again later.");
  // Free messages to try File Agent AI. Only the first few sign-ups from one connection a day
  // get them, so reinstalling over and over doesn't give endless free AI.
  const today = await env.DB.prepare("SELECT count(*) AS n FROM accounts WHERE ip_hash = ? AND created_at > ?")
    .bind(ipHash, now() - 86400).first();
  const free = (today?.n || 0) < 3 ? Number(env.FREE_MESSAGES || 0) : 0;
  const id = crypto.randomUUID();
  const token = "fa_" + randomHex(32);
  await env.DB.prepare("INSERT INTO accounts (id, token_hash, ip_hash, created_at, cost_month_key, pack_left) VALUES (?, ?, ?, ?, ?, ?)")
    .bind(id, await sha256(token), ipHash, now(), monthKey(), free).run();
  return json({ account: id, token, free });
}

// ---- what the user has left, and where to pay ------------------------------------------------
async function account(acc, env) {
  // Payment links only for signed-in accounts, so a purchase is never tied to a phone that may be lost.
  const link = (base) => (base && signedIn(acc) ? `${base}?client_reference_id=${acc.id}` : "");
  const active = acc.plan === "plus" && acc.plan_until > now();
  return json({
    account: acc.id,
    signed_in: signedIn(acc),
    in_app_pay: !!(env.STRIPE_SECRET_KEY && env.STRIPE_PUBLISHABLE_KEY),
    can_manage: !!(env.STRIPE_SECRET_KEY && acc.stripe_customer && acc.stripe_subscription),
    plan: active ? "plus" : "free",
    plan_until: acc.plan_until,
    monthly_left: active ? acc.monthly_left : 0,
    pack_left: acc.pack_left,
    plan_messages: Number(env.PLAN_MESSAGES),
    pack_messages: Number(env.PACK_MESSAGES),
    plan_link: link(env.PLAN_LINK),
    pack_link: link(env.PACK_LINK),
  });
}

// ---- credits --------------------------------------------------------------------------------
// Returns "ok" or why not: no_credit, too_many_steps, slow_down, cost_cap.
async function useStep(acc, requestId, env) {
  const db = env.DB;
  const key = monthKey();
  let cost = acc.cost_month;
  if (acc.cost_month_key !== key) {
    await db.prepare("UPDATE accounts SET cost_month = 0, cost_month_key = ? WHERE id = ?").bind(key, acc.id).run();
    cost = 0;
  }
  if (cost >= Number(env.COST_CAP_USD)) return "cost_cap";

  // More steps of a message already paid for.
  const more = await db.prepare(
    "UPDATE requests SET calls = calls + 1 WHERE account_id = ? AND request_id = ? AND calls < ? RETURNING calls",
  ).bind(acc.id, requestId, Number(env.MAX_STEPS)).first();
  if (more) return "ok";
  const seen = await db.prepare("SELECT 1 AS x FROM requests WHERE account_id = ? AND request_id = ?").bind(acc.id, requestId).first();
  if (seen) return "too_many_steps";

  // A new message: rate limit, then take one credit (plan first, then packs).
  const recent = await db.prepare("SELECT count(*) AS n FROM requests WHERE account_id = ? AND created_at > ?")
    .bind(acc.id, now() - 60).first();
  if ((recent?.n || 0) >= Number(env.PER_MINUTE)) return "slow_down";

  let source = null;
  const plan = await db.prepare(
    "UPDATE accounts SET monthly_left = monthly_left - 1 WHERE id = ? AND plan = 'plus' AND plan_until > ? AND monthly_left > 0 RETURNING id",
  ).bind(acc.id, now()).first();
  if (plan) source = "plan";
  else {
    const pack = await db.prepare("UPDATE accounts SET pack_left = pack_left - 1 WHERE id = ? AND pack_left > 0 RETURNING id")
      .bind(acc.id).first();
    if (pack) source = "pack";
  }
  if (!source) return "no_credit";
  await db.prepare("INSERT OR IGNORE INTO requests (account_id, request_id, source, created_at) VALUES (?, ?, ?, ?)")
    .bind(acc.id, requestId, source, now()).run();
  return "ok";
}

/**
 * Gives back the credit a message took when its first AI step failed upstream. Removing the
 * request row means a retry with the same id is charged once, as a new message.
 */
async function refundStep(acc, requestId, env) {
  const row = await env.DB.prepare(
    "DELETE FROM requests WHERE account_id = ? AND request_id = ? AND calls = 1 RETURNING source",
  ).bind(acc.id, requestId).first();
  if (row?.source === "plan") {
    await env.DB.prepare("UPDATE accounts SET monthly_left = monthly_left + 1 WHERE id = ?").bind(acc.id).run();
  } else if (row?.source === "pack") {
    await env.DB.prepare("UPDATE accounts SET pack_left = pack_left + 1 WHERE id = ?").bind(acc.id).run();
  }
}

const WHY = {
  no_credit: [402, "You have no AI messages left. Get the monthly plan or a top-up in Settings."],
  too_many_steps: [429, "This job took too many steps. Try a smaller request."],
  slow_down: [429, "Too many messages at once. Wait a minute and try again."],
  cost_cap: [429, "You have reached this month's fair-use limit. It resets on the 1st."],
};

// ---- the AI call ----------------------------------------------------------------------------
async function messages(req, acc, env, ctx) {
  const size = Number(req.headers.get("content-length") || 0);
  if (size > MAX_BODY) return fail(413, "request_too_large", "That message is too big.");
  const raw = await req.text();
  if (raw.length > MAX_BODY) return fail(413, "request_too_large", "That message is too big.");
  let body;
  try { body = JSON.parse(raw); } catch { return fail(400, "invalid_request_error", "Bad request"); }

  const requestId = (req.headers.get("x-request-id") || "").slice(0, 80);
  if (!requestId) return fail(400, "invalid_request_error", "Missing request id");
  const ok = await useStep(acc, requestId, env);
  if (ok !== "ok") return fail(WHY[ok][0], ok, WHY[ok][1]);

  // The server picks the model and limits, whatever the app sends. Each person also gets their
  // own tag in OpenRouter (a hash, not the account id), which helps it spot abuse.
  const userTag = (await sha256("user:" + acc.id)).slice(0, 32);
  const upstreamBody = addCacheMarks(stripCacheMarks({
    model: env.MODEL,
    max_tokens: Math.min(Number(body.max_tokens) || 4096, 4096),
    system: body.system,
    messages: body.messages,
    tools: body.tools,
    thinking: { type: "disabled" },
    user: userTag,
  }));
  await traceConversation(req, acc);
  return Sentry.startSpan(chatSpan(env, upstreamBody), async (span) => {
    let res;
    try {
      res = await fetch(env.UPSTREAM || OPENROUTER, {
        method: "POST",
        headers: {
          "content-type": "application/json",
          authorization: `Bearer ${env.OPENROUTER_API_KEY}`,
          "anthropic-version": "2023-06-01",
          // Shown in your OpenRouter dashboard, so you can see File Agent's usage.
          "http-referer": "https://github.com/offbr0wn/file-agent-kmp",
          "x-title": "File Agent",
        },
        body: JSON.stringify(upstreamBody),
      });
    } catch (e) {
      // The AI service couldn't be reached: the message wasn't answered, so it costs nothing.
      await refundStep(acc, requestId, env);
      throw e;
    }
    const text = await res.text();
    if (res.ok) {
      try {
        const out = JSON.parse(text);
        const u = out.usage || {};
        const p = prices(env);
        // Anthropic format counts fresh, cache-read and cache-write tokens separately.
        const usd = (u.input_tokens || 0) * p.input + (u.cache_read_input_tokens || 0) * p.cached +
          (u.cache_creation_input_tokens || 0) * p.write + (u.output_tokens || 0) * p.output;
        ctx.waitUntil(env.DB.prepare("UPDATE accounts SET cost_month = cost_month + ? WHERE id = ?").bind(usd, acc.id).run());
        endChatSpan(span, out);
      } catch {}
    } else {
      // The AI service failed or was busy (5xx, 429): give the message back, so a retry is free.
      // Only for a message's first step; a 4xx means the request itself was wrong.
      // 401 and 402 are about our own OpenRouter key or balance, never the person's.
      const ours = res.status === 401 || res.status === 402;
      if (ours || res.status >= 500 || res.status === 429) await refundStep(acc, requestId, env);
      span.setStatus({ code: 2, message: "upstream_error" });
      span.setAttribute("error.type", `http_${res.status}`);
      if (ours) {
        Sentry.captureException(new Error(`OpenRouter refused our key or balance: http_${res.status}`));
        return fail(503, "overloaded_error", "File Agent AI isn't working right now. Try again later.");
      }
    }
    return new Response(text, { status: res.status, headers: { "content-type": "application/json" } });
  });
}

// ---- Stripe ---------------------------------------------------------------------------------
async function verifyStripe(raw, header, secret) {
  const parts = Object.fromEntries((header || "").split(",").map((p) => p.split("=")));
  const t = Number(parts.t);
  const sigs = (header || "").split(",").filter((p) => p.startsWith("v1=")).map((p) => p.slice(3));
  if (!t || !sigs.length || Math.abs(now() - t) > 300) return false;
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const mac = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(`${t}.${raw}`));
  const hex = [...new Uint8Array(mac)].map((b) => b.toString(16).padStart(2, "0")).join("");
  return sigs.some((s) => s.length === hex.length && [...s].every((ch, i) => ch === hex[i]));
}

async function stripeWebhook(req, env) {
  const raw = await req.text();
  if (!env.STRIPE_WEBHOOK_SECRET || !(await verifyStripe(raw, req.headers.get("stripe-signature"), env.STRIPE_WEBHOOK_SECRET))) {
    return new Response("bad signature", { status: 400 });
  }
  const event = JSON.parse(raw);
  const db = env.DB;
  const seen = await db.prepare("INSERT OR IGNORE INTO payment_events (event_id, kind, created_at) VALUES (?, ?, ?) RETURNING event_id")
    .bind(event.id, event.type, now()).first();
  if (!seen) return json({ ok: true, repeat: true });
  try {
    await applyStripeEvent(event, env);
  } catch (e) {
    // Not applied (Stripe or the database failed): forget the event so Stripe's retry applies it,
    // instead of being skipped as a repeat and losing a purchase or a refund.
    await db.prepare("DELETE FROM payment_events WHERE event_id = ?").bind(event.id).run().catch(() => {});
    throw e;
  }
  return json({ ok: true });
}

// Stripe collects a renewal about an hour after the paid month ends (the invoice is a draft until
// then). Plus stays on for these extra seconds, so it doesn't switch off every month while waiting.
// Cancelling still ends it on time: Stripe sends customer.subscription.deleted.
const RENEWAL_WAIT = 3 * 3600;
const paidUntil = (invoice) => (invoice.lines?.data?.[0]?.period?.end || now() + 31 * 86400) + RENEWAL_WAIT;

/** Applies one new Stripe event to the account it is for. Throws if it couldn't. */
async function applyStripeEvent(event, env) {
  const o = event.data?.object || {};
  const db = env.DB;
  const byCustomer = async (c) => (c ? db.prepare("SELECT id FROM accounts WHERE stripe_customer = ?").bind(c).first() : null);
  const planMsgs = Number(env.PLAN_MESSAGES), packMsgs = Number(env.PACK_MESSAGES);

  if (event.type === "checkout.session.completed" && o.payment_status !== "unpaid") {
    const id = o.client_reference_id;
    if (!id) return; // no account to give it to
    if (o.mode === "subscription") {
      await db.prepare(
        "UPDATE accounts SET plan = 'plus', plan_until = max(plan_until, ?), monthly_left = ?, stripe_customer = coalesce(?, stripe_customer), stripe_subscription = ? WHERE id = ?",
      ).bind(now() + 32 * 86400, planMsgs, o.customer || null, o.subscription || null, id).run();
    } else if (o.mode === "payment") {
      await db.prepare("UPDATE accounts SET pack_left = pack_left + ?, stripe_customer = coalesce(stripe_customer, ?) WHERE id = ?")
        .bind(packMsgs, o.customer || null, id).run();
    }
  } else if (event.type === "payment_intent.succeeded" && o.metadata?.kind === "pack" && o.metadata?.account) {
    // In-app top-up (payment sheet).
    await db.prepare("UPDATE accounts SET pack_left = pack_left + ?, stripe_customer = coalesce(stripe_customer, ?) WHERE id = ?")
      .bind(packMsgs, o.customer || null, o.metadata.account).run();
  } else if (event.type === "invoice.paid" && o.billing_reason === "subscription_create") {
    // In-app Plus (payment sheet): the first invoice is paid, so Plus starts.
    const acc = await byCustomer(o.customer);
    const end = paidUntil(o);
    const subId = o.parent?.subscription_details?.subscription || o.subscription || null;
    if (acc) await db.prepare("UPDATE accounts SET plan = 'plus', plan_until = max(plan_until, ?), monthly_left = ?, stripe_subscription = coalesce(?, stripe_subscription) WHERE id = ?")
      .bind(end, planMsgs, subId, acc.id).run();
  } else if (event.type === "invoice.paid" && o.billing_reason === "subscription_cycle") {
    const acc = await byCustomer(o.customer);
    const end = paidUntil(o);
    if (acc) await db.prepare("UPDATE accounts SET plan = 'plus', plan_until = ?, monthly_left = ? WHERE id = ?").bind(end, planMsgs, acc.id).run();
  } else if (event.type === "charge.refunded" && o.refunded && o.payment_intent && env.STRIPE_SECRET_KEY) {
    // A full refund takes back what was bought: top-up messages, or Plus (and stops the subscription).
    const pi = await stripeApi(env, "GET", `payment_intents/${o.payment_intent}`);
    const acc = pi.metadata?.account ? { id: pi.metadata.account } : await byCustomer(o.customer || pi.customer);
    if (acc) {
      const isPlan = (pi.description || "").startsWith("Subscription");
      const pack = pi.metadata?.kind === "pack" || (!isPlan && pi.amount === (await stripeApi(env, "GET", `prices/${env.PACK_PRICE}`)).unit_amount);
      if (pack) {
        await db.prepare("UPDATE accounts SET pack_left = max(0, pack_left - ?) WHERE id = ?").bind(packMsgs, acc.id).run();
      } else if (isPlan) {
        const row = await db.prepare("SELECT stripe_subscription FROM accounts WHERE id = ?").bind(acc.id).first();
        const refunded = await subscriptionPaidBy(env, pi);
        if (refunded && row?.stripe_subscription && refunded !== row.stripe_subscription) {
          // An older Plus, bought again since: stop that one, and leave the one running now.
          await stripeApi(env, "DELETE", `subscriptions/${refunded}`).catch(() => {});
          return;
        }
        await db.prepare("UPDATE accounts SET plan = 'free', monthly_left = 0, plan_until = ? WHERE id = ?").bind(now(), acc.id).run();
        if (row?.stripe_subscription) await stripeApi(env, "DELETE", `subscriptions/${row.stripe_subscription}`).catch(() => {});
      }
    }
  } else if (event.type === "customer.subscription.deleted") {
    // Only the subscription Plus runs on now. An older one that ends after a new one was bought changes nothing.
    await db.prepare(
      "UPDATE accounts SET plan = 'free', monthly_left = 0, plan_until = ? WHERE stripe_customer = ? AND (stripe_subscription IS NULL OR stripe_subscription = coalesce(?, stripe_subscription))",
    ).bind(now(), o.customer || null, o.id || null).run();
  }
}

/** The subscription a payment was for, or null when Stripe doesn't say. */
async function subscriptionPaidBy(env, pi) {
  try {
    const q = new URLSearchParams({ "payment[type]": "payment_intent", "payment[payment_intent]": pi.id, limit: "1" });
    const invoice = pi.invoice || (await stripeApi(env, "GET", `invoice_payments?${q}`)).data?.[0]?.invoice;
    if (!invoice) return null;
    const i = await stripeApi(env, "GET", `invoices/${invoice}`);
    return i.parent?.subscription_details?.subscription || i.subscription || null;
  } catch (e) {
    console.error("refund: no subscription found", e.message);
    return null;
  }
}

// ---- In-app payments with Stripe (GitHub version) -------------------------------------------
// The app shows Stripe's own payment sheet (Google Pay or card). This server creates the
// payment with Stripe and hands the app a one-time client secret; the webhook adds messages.
async function stripeApi(env, method, path, params) {
  const body = params ? new URLSearchParams(params) : undefined;
  const res = await fetch(`${env.STRIPE_API || "https://api.stripe.com"}/v1/${path}`, {
    method,
    headers: { authorization: `Bearer ${env.STRIPE_SECRET_KEY}`, ...(body ? { "content-type": "application/x-www-form-urlencoded" } : {}) },
    body,
  });
  const data = await res.json();
  if (!res.ok) throw new Error("stripe " + res.status + ": " + (data.error?.message || ""));
  return data;
}

async function stripeCustomer(acc, env) {
  if (acc.stripe_customer) return acc.stripe_customer;
  const c = await stripeApi(env, "POST", "customers", { "metadata[account]": acc.id, "metadata[app]": "file-agent" });
  await env.DB.prepare("UPDATE accounts SET stripe_customer = coalesce(stripe_customer, ?) WHERE id = ?").bind(c.id, acc.id).run();
  const fresh = await env.DB.prepare("SELECT stripe_customer FROM accounts WHERE id = ?").bind(acc.id).first();
  return fresh.stripe_customer;
}

async function stripePay(req, acc, env) {
  if (!env.STRIPE_SECRET_KEY || !env.STRIPE_PUBLISHABLE_KEY) return fail(503, "api_error", "Payments aren't switched on yet.");
  if (!signedIn(acc)) return fail(403, "sign_in", "Sign in to buy, so your purchase is never lost.");
  let b;
  try { b = await req.json(); } catch { return fail(400, "invalid_request_error", "Bad request"); }
  const customer = await stripeCustomer(acc, env);
  if (b.product === "plus") {
    if (acc.plan === "plus" && acc.plan_until > now()) return fail(409, "invalid_request_error", "You already have Plus.");
    // Plus ran out, but its subscription may still be there with a renewal that failed, and Stripe keeps
    // trying it. Stop it first, or both would charge.
    await stopStripePlus(acc, env);
    // Starts the subscription unpaid; paying the first invoice in the sheet makes it active.
    const sub = await stripeApi(env, "POST", "subscriptions", {
      customer,
      "items[0][price]": env.PLAN_PRICE,
      payment_behavior: "default_incomplete",
      "payment_settings[save_default_payment_method]": "on_subscription",
      "metadata[account]": acc.id,
      "metadata[app]": "file-agent",
      "expand[0]": "latest_invoice.confirmation_secret",
    });
    const secret = sub.latest_invoice?.confirmation_secret?.client_secret;
    if (!secret) throw new Error("no client secret on subscription");
    return json({ client_secret: secret, publishable_key: env.STRIPE_PUBLISHABLE_KEY, product: "plus" });
  }
  if (b.product === "topup") {
    const price = await stripeApi(env, "GET", `prices/${env.PACK_PRICE}`);
    const pi = await stripeApi(env, "POST", "payment_intents", {
      customer,
      amount: String(price.unit_amount),
      currency: price.currency,
      "automatic_payment_methods[enabled]": "true",
      description: `File Agent top-up: ${env.PACK_MESSAGES} messages`,
      "metadata[account]": acc.id,
      "metadata[kind]": "pack",
      "metadata[app]": "file-agent",
    });
    return json({ client_secret: pi.client_secret, publishable_key: env.STRIPE_PUBLISHABLE_KEY, product: "topup" });
  }
  return fail(400, "invalid_request_error", "Unknown product");
}

/** A Stripe page where the user can change their card or cancel Plus. */
async function stripePortal(acc, env) {
  if (!env.STRIPE_SECRET_KEY) return fail(503, "api_error", "Payments aren't switched on yet.");
  if (!acc.stripe_customer) return fail(404, "not_found", "No Stripe subscription on this account.");
  const s = await stripeApi(env, "POST", "billing_portal/sessions", { customer: acc.stripe_customer });
  return json({ url: s.url });
}

/** Accounts listed in OWNER_ACCOUNTS (the app's owner) always have Plus, refilled every 30 days. */
async function ownerPlus(acc, env) {
  const owners = (env.OWNER_ACCOUNTS || "").split(",").map((x) => x.trim()).filter(Boolean);
  const reviewer = acc?.email_hash && env.REVIEW_EMAIL && env.REVIEW_CODE &&
    acc.email_hash === (await sha256("email:" + cleanEmail(env.REVIEW_EMAIL)));
  if (!acc || (!owners.includes(acc.id) && !reviewer)) return acc;
  if (acc.plan === "plus" && acc.plan_until > now()) return acc;
  const until = now() + 30 * 86400, left = Number(env.PLAN_MESSAGES);
  await env.DB.prepare("UPDATE accounts SET plan = 'plus', plan_until = ?, monthly_left = ? WHERE id = ?").bind(until, left, acc.id).run();
  return { ...acc, plan: "plus", plan_until: until, monthly_left: left };
}

// ---- public pages: privacy policy, and reports of bad AI replies ------------------------------
const privacyPage = (email) => `<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>File Agent privacy policy</title>
<style>body{margin:0;background:#121212;color:#F2F2F2;font:17px/1.6 Roboto,system-ui,sans-serif}
main{max-width:680px;margin:0 auto;padding:40px 22px 80px}h1{font-size:38px;line-height:1.1;letter-spacing:-1px;margin:0 0 6px}
h1 span{color:#FF8A4C}h2{font-size:20px;margin:32px 0 6px}p,li{color:#D6D6D6}a{color:#FF8A4C}.d{color:#909090;font-size:15px}</style></head>
<body><main>
<h1>File Agent<br><span>privacy policy.</span></h1>
<p class="d">Last updated: 22 December 2026</p>
<p>File Agent is made by Shashank (OffBrown) in the UK. Contact: <a href="mailto:${email}">${email}</a></p>
<h2>No account needed</h2>
<p>You can use File Agent, its file manager and 10 free AI messages without an account. An account is only needed for Plus, top-ups and cloud backup.</p>
<h2>What stays on your phone</h2>
<p>Your files, folders, NAS passwords and AI keys stay on your phone. Passwords and keys are encrypted with Android Keystore. File Agent has no ads and no tracking. The only diagnostics are the crash reports and AI timings below.</p>
<h2>Signing in</h2>
<p>You sign in with Google (Play version) or with a code sent to your email (GitHub version). We keep a one-way code (hash) made from your Google account ID or email, so we can find your account on any phone. We do not keep your email address or name. To send a sign-in code we pass your email to our email provider (Resend) once.</p>
<h2>What is sent, and when</h2>
<ul>
<li><b>File Agent AI:</b> when you send a message, we pass your message, file names, sizes, dates and any picture or video frame the AI looks at to an AI provider (OpenRouter, then Anthropic) to make a reply. We do not keep your messages. We keep an account ID, your message balance and a usage count.</li>
<li><b>Your own key:</b> your messages, file names, sizes, dates and any picture or video frame the AI looks at go straight from your phone to the AI provider you choose in the app (Claude, OpenAI, Gemini, DeepSeek, Mistral, Groq, OpenRouter, Grok, or another service whose address you enter), under your own account with them. We never see them.</li>
<li><b>On-phone AI:</b> nothing leaves your phone.</li>
</ul>
<h2>Crash reports</h2>
<p>If the app or our server crashes, a crash report is sent to Sentry (our error-tracking provider) so we can fix it. It holds what went wrong in the code, the app version, your phone's model and Android version, and a random install ID. It does not hold your files, file names, folder names, messages, account or email. For File Agent AI, our server also sends Sentry how long each AI step took, how many tokens it used and the names of the actions the AI chose (like "list folder"), grouped by a random chat code. Never your messages, file names or what the actions were done to. Sentry keeps reports for up to 90 days.</p>
<h2>Backups</h2>
<ul>
<li><b>Phone backup:</b> your chats are included in your Google backup, which Android encrypts. Keys and passwords are left out.</li>
<li><b>Cloud backup</b> (optional, Plus, needs sign-in): chats and pictures are encrypted on your phone and stored with your account, so you can restore them on a new phone. Our server holds the key, and uses it only to restore them to your signed-in phones.</li>
</ul>
<h2>Payments</h2>
<p>Google Play (Play version) or Stripe (GitHub version) handles payments. We never see your card details. We keep a record that you paid.</p>
<h2>Reporting a reply</h2>
<p>If you report an AI reply, we store that reply's text so we can check it. It is not linked to your account.</p>
<h2>Deleting your data</h2>
<p>In the app: Settings &gt; Delete my data. Or on the web: <a href="/delete">file-agent.shashank201011.workers.dev/delete</a>. This deletes your account, messages left and cloud backup straight away. Uninstalling the app removes everything on your phone.</p>
<h2>Children</h2>
<p>File Agent is not for children under 13.</p>
<h2>Changes</h2>
<p>We will update this page and the date above if anything changes.</p>
</main></body></html>`;

async function report(req, env) {
  let b;
  try { b = await req.json(); } catch { return fail(400, "invalid_request_error", "Bad request"); }
  const reply = String(b.reply || "").slice(0, 4000).trim();
  if (!reply) return fail(400, "invalid_request_error", "Nothing to report");
  const ipHash = await sha256("ip:" + (req.headers.get("cf-connecting-ip") || ""));
  const recent = await env.DB.prepare("SELECT count(*) AS n FROM reports WHERE ip_hash = ? AND created_at > ?").bind(ipHash, now() - 3600).first();
  if ((recent?.n || 0) >= 20) return fail(429, "rate_limit_error", "Too many reports. Try later.");
  await env.DB.prepare("INSERT INTO reports (ip_hash, reply, reason, created_at) VALUES (?, ?, ?, ?)")
    .bind(ipHash, reply, String(b.reason || "").slice(0, 200), now()).run();
  return json({ ok: true });
}

// ---- Google Play ----------------------------------------------------------------------------
// The app sends each Play purchase here. We ask Google if it is real before adding messages.
// Auth is a service account: we sign a short JWT with its key and swap it for an access token.
const GOOGLE_TOKEN = "https://oauth2.googleapis.com/token";
const PUBLISHER = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications";
let googleToken = { value: "", until: 0 };

const b64url = (bytes) => btoa(String.fromCharCode(...new Uint8Array(bytes))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
const b64urlText = (t) => b64url(new TextEncoder().encode(t));

async function googleAccess(env) {
  if (googleToken.value && googleToken.until > now() + 60) return googleToken.value;
  const sa = JSON.parse(env.GOOGLE_PLAY_SA);
  const pem = sa.private_key.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  const der = Uint8Array.from(atob(pem), (ch) => ch.charCodeAt(0));
  const key = await crypto.subtle.importKey("pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const aud = env.GOOGLE_TOKEN_URL || GOOGLE_TOKEN;
  const head = b64urlText(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = b64urlText(JSON.stringify({
    iss: sa.client_email, scope: "https://www.googleapis.com/auth/androidpublisher", aud, iat: now(), exp: now() + 3600,
  }));
  const sig = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(`${head}.${claims}`));
  const res = await fetch(aud, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion: `${head}.${claims}.${b64url(sig)}` }),
  });
  if (!res.ok) throw new Error("google auth " + res.status);
  const t = await res.json();
  googleToken = { value: t.access_token, until: now() + (t.expires_in || 3600) };
  return googleToken.value;
}

async function googleGet(env, path) {
  const base = env.PLAY_API || PUBLISHER;
  const res = await fetch(`${base}/${env.PACKAGE}/purchases/${path}`, {
    headers: { authorization: `Bearer ${await googleAccess(env)}` },
  });
  if (res.status === 404 || res.status === 400 || res.status === 410) return null; // not a real purchase
  if (!res.ok) throw new Error("google " + res.status);
  return res.json();
}

/** Asks Google about a subscription. Returns { active, expiry } or null when it isn't ours. */
async function playSubscription(env, token) {
  const s = await googleGet(env, `subscriptionsv2/tokens/${encodeURIComponent(token)}`);
  if (!s) return null;
  const items = (s.lineItems || []).filter((l) => l.productId === env.PLAY_PLUS_ID);
  if (!items.length) return null;
  const expiry = Math.max(...items.map((l) => Math.floor(Date.parse(l.expiryTime) / 1000) || 0));
  // CANCELED means it won't renew, but the month already paid for runs until it expires.
  const paid = ["SUBSCRIPTION_STATE_ACTIVE", "SUBSCRIPTION_STATE_IN_GRACE_PERIOD", "SUBSCRIPTION_STATE_CANCELED"];
  const active = paid.includes(s.subscriptionState) && expiry > now();
  return { active, expiry };
}

/** Gives Plus for a Play subscription. A new paid period refills the monthly messages. */
async function grantPlaySub(env, acc, token, sub) {
  const db = env.DB;
  const row = await db.prepare("SELECT account_id, expiry FROM play_purchases WHERE token = ?").bind(token).first();
  const planMsgs = Number(env.PLAN_MESSAGES);
  if (!sub.active) {
    await db.prepare("UPDATE accounts SET plan = 'free', monthly_left = 0, plan_until = ?, play_checked_at = ? WHERE id = ? AND play_token = ?")
      .bind(now(), now(), acc.id, token).run();
    return false;
  }
  let left = planMsgs;
  if (row && row.account_id !== acc.id) {
    // The same Google account on a new install (or a restored key): move Plus across, with what was left.
    const old = await db.prepare("SELECT monthly_left FROM accounts WHERE id = ?").bind(row.account_id).first();
    if (row.expiry >= sub.expiry) left = old?.monthly_left ?? planMsgs;
    await db.prepare("UPDATE accounts SET plan = 'free', monthly_left = 0, play_token = NULL WHERE id = ? AND play_token = ?")
      .bind(row.account_id, token).run();
  } else if (row && row.expiry >= sub.expiry) {
    // Same period as before: nothing new, keep what is left.
    left = null;
  }
  await db.prepare(
    "INSERT INTO play_purchases (token, account_id, product, kind, expiry, created_at) VALUES (?, ?, ?, 'subs', ?, ?) " +
    "ON CONFLICT(token) DO UPDATE SET account_id = excluded.account_id, expiry = excluded.expiry",
  ).bind(token, acc.id, env.PLAY_PLUS_ID, sub.expiry, now()).run();
  if (left === null) {
    await db.prepare("UPDATE accounts SET plan = 'plus', plan_until = ?, play_token = ?, play_checked_at = ? WHERE id = ?")
      .bind(sub.expiry, token, now(), acc.id).run();
  } else {
    await db.prepare("UPDATE accounts SET plan = 'plus', plan_until = ?, monthly_left = ?, play_token = ?, play_checked_at = ? WHERE id = ?")
      .bind(sub.expiry, left, token, now(), acc.id).run();
  }
  return true;
}

async function playVerify(req, acc, env) {
  if (!env.GOOGLE_PLAY_SA) return fail(503, "api_error", "Play payments aren't set up yet.");
  if (!signedIn(acc)) return fail(403, "sign_in", "Sign in to buy, so your purchase is never lost.");
  let b;
  try { b = await req.json(); } catch { return fail(400, "invalid_request_error", "Bad request"); }
  const token = String(b.token || "");
  if (token.length < 10 || token.length > 4096) return fail(400, "invalid_request_error", "Bad purchase");

  if (b.kind === "subs") {
    if (b.product !== env.PLAY_PLUS_ID) return fail(400, "invalid_request_error", "Unknown product");
    // Already known for this account and still paid up: no need to ask Google again.
    const known = await env.DB.prepare("SELECT expiry FROM play_purchases WHERE token = ? AND account_id = ?").bind(token, acc.id).first();
    if (known && known.expiry > now() && acc.play_token === token) return json({ ok: true, plan: "plus", known: true });
    const sub = await playSubscription(env, token);
    if (!sub) return fail(402, "invalid_request_error", "Google Play doesn't know this purchase.");
    const on = await grantPlaySub(env, acc, token, sub);
    return on ? json({ ok: true, plan: "plus" }) : fail(402, "invalid_request_error", "This subscription has ended.");
  }

  if (b.kind === "inapp") {
    if (b.product !== env.PLAY_TOPUP_ID) return fail(400, "invalid_request_error", "Unknown product");
    const done = await env.DB.prepare("SELECT account_id FROM play_purchases WHERE token = ?").bind(token).first();
    if (done) return json({ ok: true, repeat: true }); // counted already; the app can use it up now
    const p = await googleGet(env, `products/${encodeURIComponent(b.product)}/tokens/${encodeURIComponent(token)}`);
    if (!p || p.purchaseState !== 0) return fail(402, "invalid_request_error", "Google Play doesn't show this as paid.");
    const qty = Math.max(1, Number(p.quantity) || 1);
    const first = await env.DB.prepare(
      "INSERT OR IGNORE INTO play_purchases (token, account_id, product, kind, created_at) VALUES (?, ?, ?, 'inapp', ?) RETURNING token",
    ).bind(token, acc.id, b.product, now()).first();
    if (first) {
      try {
        await env.DB.prepare("UPDATE accounts SET pack_left = pack_left + ? WHERE id = ?").bind(Number(env.PACK_MESSAGES) * qty, acc.id).run();
      } catch (e) {
        // Not added: forget the purchase so the app's retry adds the messages, instead of "counted already".
        await env.DB.prepare("DELETE FROM play_purchases WHERE token = ? AND account_id = ?").bind(token, acc.id).run().catch(() => {});
        throw e;
      }
    }
    return json({ ok: true });
  }
  return fail(400, "invalid_request_error", "Bad request");
}

/**
 * Play doesn't tell us about renewals here, so when a Plus period has run out we ask Google once
 * (at most every 10 minutes). A renewal refills the month; an ended subscription turns Plus off.
 */
async function playRenewal(acc, env) {
  if (!acc.play_token || !env.GOOGLE_PLAY_SA) return acc;
  if (acc.plan_until > now() || acc.play_checked_at > now() - 600) return acc;
  try {
    const sub = await playSubscription(env, acc.play_token);
    if (sub) await grantPlaySub(env, acc, acc.play_token, sub);
    else await env.DB.prepare("UPDATE accounts SET play_checked_at = ? WHERE id = ?").bind(now(), acc.id).run();
    return (await env.DB.prepare("SELECT * FROM accounts WHERE id = ?").bind(acc.id).first()) || acc;
  } catch {
    return acc; // Google unreachable: try again later
  }
}

// ---- Sign in with Google --------------------------------------------------------------------
// Only needed for Plus, top-ups and cloud backup. The app sends Google's ID token; we check
// Google's signature and keep a hash of the Google account ID. No email or name is stored.
let googleKeys = { keys: [], until: 0 };

async function googleKey(env, kid) {
  if (googleKeys.until < now() || !googleKeys.keys.some((k) => k.kid === kid)) {
    const res = await fetch(env.GOOGLE_JWKS_URL || "https://www.googleapis.com/oauth2/v3/certs");
    if (!res.ok) throw new Error("google keys " + res.status);
    googleKeys = { keys: (await res.json()).keys || [], until: now() + 3600 };
  }
  const jwk = googleKeys.keys.find((k) => k.kid === kid);
  return jwk ? crypto.subtle.importKey("jwk", jwk, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["verify"]) : null;
}

const fromB64url = (t) => Uint8Array.from(atob(t.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((t.length + 3) % 4)), (c) => c.charCodeAt(0));

/** Checks a Google ID token. Returns its claims, or null if it isn't a real, current one for this app. */
async function checkGoogleToken(env, idToken) {
  const parts = String(idToken || "").split(".");
  if (parts.length !== 3) return null;
  let head, claims;
  try {
    head = JSON.parse(new TextDecoder().decode(fromB64url(parts[0])));
    claims = JSON.parse(new TextDecoder().decode(fromB64url(parts[1])));
  } catch { return null; }
  if (head.alg !== "RS256") return null;
  const key = await googleKey(env, head.kid);
  if (!key) return null;
  const ok = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", key, fromB64url(parts[2]), new TextEncoder().encode(`${parts[0]}.${parts[1]}`));
  if (!ok) return null;
  if (!["accounts.google.com", "https://accounts.google.com"].includes(claims.iss)) return null;
  if (claims.aud !== env.GOOGLE_CLIENT_ID) return null;
  if (!(claims.exp > now()) || !claims.sub) return null;
  return claims;
}

async function signInGoogle(req, acc, env) {
  if (!env.GOOGLE_CLIENT_ID) return fail(503, "api_error", "Sign in isn't set up yet.");
  let b;
  try { b = await req.json(); } catch { return fail(400, "invalid_request_error", "Bad request"); }
  const claims = await checkGoogleToken(env, b.id_token);
  if (!claims) return fail(401, "authentication_error", "Google sign-in didn't work. Try again.");
  return linkIdentity(acc, env, "google_hash", await sha256("google:" + claims.sub));
}

/** Signed in with Google (Play version) or an email code (GitHub version). */
const signedIn = (acc) => !!(acc.google_hash || acc.email_hash);

/**
 * Ties this phone to a signed-in identity. First time: this phone's account becomes it.
 * Already used on another phone: this phone gets a key for that account, and its spare
 * not-signed-in account is removed (free messages don't carry over).
 */
async function linkIdentity(acc, env, column, hash) {
  const existing = await env.DB.prepare(`SELECT * FROM accounts WHERE ${column} = ?`).bind(hash).first();
  if (existing && existing.id === acc.id) return json({ ok: true, signed_in: true });
  if (!existing && !signedIn(acc)) {
    await env.DB.prepare(`UPDATE accounts SET ${column} = ? WHERE id = ?`).bind(hash, acc.id).run();
    return json({ ok: true, signed_in: true });
  }
  let target = existing;
  if (!target) {
    const id = crypto.randomUUID();
    await env.DB.prepare(`INSERT INTO accounts (id, token_hash, ${column}, ip_hash, created_at, cost_month_key) VALUES (?, ?, ?, '', ?, ?)`)
      .bind(id, await sha256("unused:" + randomHex(16)), hash, now(), monthKey()).run();
    target = { id };
  }
  const token = "fa_" + randomHex(32);
  await env.DB.prepare("INSERT INTO tokens (token_hash, account_id, created_at) VALUES (?, ?, ?)").bind(await sha256(token), target.id, now()).run();
  if (!signedIn(acc)) {
    await env.DB.batch([
      env.DB.prepare("DELETE FROM requests WHERE account_id = ?").bind(acc.id),
      env.DB.prepare("DELETE FROM accounts WHERE id = ?").bind(acc.id),
    ]);
  }
  return json({ ok: true, signed_in: true, token });
}

// ---- Sign in with an email code (GitHub version) ---------------------------------------------
// We email a 6-digit code and keep only a hash of the email address, never the address itself.
const cleanEmail = (e) => String(e || "").trim().toLowerCase();
const emailOk = (e) => e.length <= 254 && /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(e);

const emailOn = (env) => !!(env.EMAIL_FROM && (env.BREVO_API_KEY || env.RESEND_API_KEY));

async function sendCodeEmail(env, to, code) {
  const subject = `${code} is your File Agent code`;
  const text = `Your File Agent code is ${code}\n\nIt works for 10 minutes. If you didn't ask for it, you can ignore this email.`;
  const html = `<div style="font:16px/1.5 system-ui,sans-serif"><p>Your File Agent code is</p><p style="font-size:32px;font-weight:700;letter-spacing:6px">${code}</p><p style="color:#666">It works for 10 minutes. If you didn't ask for it, you can ignore this email.</p></div>`;
  if (env.BREVO_API_KEY) {
    // Brevo: works without your own domain (it sends on your behalf from its own address).
    const res = await fetch(env.BREVO_URL || "https://api.brevo.com/v3/smtp/email", {
      method: "POST",
      headers: { "api-key": env.BREVO_API_KEY, "content-type": "application/json", accept: "application/json" },
      body: JSON.stringify({ sender: { name: "File Agent", email: env.EMAIL_FROM }, to: [{ email: to }], subject, textContent: text, htmlContent: html }),
    });
    if (!res.ok) throw new Error("email " + res.status);
    return;
  }
  const res = await fetch(env.RESEND_URL || "https://api.resend.com/emails", {
    method: "POST",
    headers: { authorization: `Bearer ${env.RESEND_API_KEY}`, "content-type": "application/json" },
    body: JSON.stringify({
      from: `File Agent <${env.EMAIL_FROM}>`,
      to: [to],
      subject: `${code} is your File Agent code`,
      text: `Your File Agent code is ${code}\n\nIt works for 10 minutes. If you didn't ask for it, you can ignore this email.`,
      html: `<div style="font:16px/1.5 system-ui,sans-serif"><p>Your File Agent code is</p><p style="font-size:32px;font-weight:700;letter-spacing:6px">${code}</p><p style="color:#666">It works for 10 minutes. If you didn't ask for it, you can ignore this email.</p></div>`,
    }),
  });
  if (!res.ok) throw new Error("email " + res.status);
}

/** Emails a code. Limits: 3 codes an hour per email, 10 an hour per connection. */
async function emailStart(req, env) {
  if (!emailOn(env)) return fail(503, "api_error", "Email sign-in isn't set up yet.");
  let b;
  try { b = await req.json(); } catch { return fail(400, "invalid_request_error", "Bad request"); }
  const email = cleanEmail(b.email);
  if (!emailOk(email)) return fail(400, "invalid_request_error", "That email doesn't look right.");
  if (isReviewer(env, email)) return json({ ok: true }); // reviewers already have their code
  const ipHash = await sha256("ip:" + (req.headers.get("cf-connecting-ip") || ""));
  const eh = await sha256("email:" + email);
  const row = await env.DB.prepare("SELECT * FROM email_codes WHERE email_hash = ?").bind(eh).first();
  const fresh = !row || row.hour_start < now() - 3600;
  if (!fresh && row.sent_in_hour >= 3) return fail(429, "rate_limit_error", "Too many codes. Wait an hour and try again.");
  const ipKey = await sha256("ipcodes:" + ipHash + ":" + Math.floor(now() / 3600));
  const ipRow = await env.DB.prepare("SELECT attempts FROM email_codes WHERE email_hash = ?").bind(ipKey).first();
  if ((ipRow?.attempts || 0) >= 10) return fail(429, "rate_limit_error", "Too many codes. Wait an hour and try again.");
  const code = String(crypto.getRandomValues(new Uint32Array(1))[0] % 1000000).padStart(6, "0");
  await env.DB.batch([
    env.DB.prepare(
      "INSERT INTO email_codes (email_hash, code_hash, expires, attempts, sent_in_hour, hour_start) VALUES (?, ?, ?, 0, 1, ?) " +
      "ON CONFLICT(email_hash) DO UPDATE SET code_hash = excluded.code_hash, expires = excluded.expires, attempts = 0, " +
      "sent_in_hour = CASE WHEN email_codes.hour_start < ? THEN 1 ELSE email_codes.sent_in_hour + 1 END, " +
      "hour_start = CASE WHEN email_codes.hour_start < ? THEN excluded.hour_start ELSE email_codes.hour_start END",
    ).bind(eh, await sha256("code:" + eh + ":" + code), now() + 600, now(), now() - 3600, now() - 3600),
    // Per-connection counter, kept in the same table under a separate hashed key.
    env.DB.prepare(
      "INSERT INTO email_codes (email_hash, code_hash, expires, attempts) VALUES (?, '', ?, 1) " +
      "ON CONFLICT(email_hash) DO UPDATE SET attempts = attempts + 1",
    ).bind(ipKey, now() + 3600),
  ]);
  await sendCodeEmail(env, email, code);
  return json({ ok: true });
}

/** The Play reviewer login: only on when both REVIEW_EMAIL and a 6-digit REVIEW_CODE secret are set. */
const isReviewer = (env, email) =>
  !!(env.REVIEW_EMAIL && /^\d{6}$/.test(env.REVIEW_CODE || "") && email === cleanEmail(env.REVIEW_EMAIL));

/** Checks a code. Five wrong tries and the code stops working. Returns the email's hash or a reply. */
async function checkEmailCode(env, b) {
  const email = cleanEmail(b.email);
  const code = String(b.code || "").replace(/\D/g, "");
  // Google Play's app reviewers sign in with a fixed email and code (no inbox needed).
  if (isReviewer(env, email) && code.length === 6 && (await sha256("rc:" + code)) === (await sha256("rc:" + env.REVIEW_CODE))) {
    return { hash: await sha256("email:" + email) };
  }
  if (!emailOk(email) || code.length !== 6) return { reply: fail(400, "invalid_request_error", "Type the 6-digit code from the email.") };
  const eh = await sha256("email:" + email);
  const row = await env.DB.prepare("SELECT * FROM email_codes WHERE email_hash = ?").bind(eh).first();
  if (!row || !row.code_hash || row.expires < now() || row.attempts >= 5) {
    return { reply: fail(401, "authentication_error", "That code has run out. Ask for a new one.") };
  }
  if ((await sha256("code:" + eh + ":" + code)) !== row.code_hash) {
    await env.DB.prepare("UPDATE email_codes SET attempts = attempts + 1 WHERE email_hash = ?").bind(eh).run();
    return { reply: fail(401, "authentication_error", "That code isn't right. Check the email and try again.") };
  }
  await env.DB.prepare("UPDATE email_codes SET code_hash = '', expires = 0 WHERE email_hash = ?").bind(eh).run(); // one use only
  return { hash: eh };
}

async function emailVerify(req, acc, env) {
  let b;
  try { b = await req.json(); } catch { return fail(400, "invalid_request_error", "Bad request"); }
  const r = await checkEmailCode(env, b);
  return r.reply || linkIdentity(acc, env, "email_hash", r.hash);
}

/** Web deletion with an email code, for people who no longer have the app. */
async function deleteWithEmail(req, env) {
  let b;
  try { b = await req.json(); } catch { return fail(400, "invalid_request_error", "Bad request"); }
  const r = await checkEmailCode(env, b);
  if (r.reply) return r.reply;
  const acc = await env.DB.prepare("SELECT * FROM accounts WHERE email_hash = ?").bind(r.hash).first();
  if (!acc) return fail(404, "not_found", "No File Agent account for this email.");
  return deleteAccount(acc, env);
}

/** Signs this phone out: its key stops working. The account and backup stay for other phones. */
async function signOut(req, acc, env) {
  const auth = req.headers.get("authorization") || "";
  const h = await sha256(auth.startsWith("Bearer ") ? auth.slice(7).trim() : "");
  await env.DB.batch([
    env.DB.prepare("DELETE FROM tokens WHERE token_hash = ?").bind(h),
    // The phone that first signed in uses the account's own key: swap it for one nobody has,
    // so it stops working too (a copied account key included). Other phones keep theirs.
    env.DB.prepare("UPDATE accounts SET token_hash = ? WHERE id = ? AND token_hash = ?")
      .bind(await sha256("unused:" + randomHex(16)), acc.id, h),
  ]);
  return json({ ok: true });
}

// The cloud backup key. Kept on the server, locked with BACKUP_MASTER_KEY, given only to the
// account's signed-in phones. Backups are encrypted with it before upload.
async function masterKey(env) {
  const raw = Uint8Array.from(atob(env.BACKUP_MASTER_KEY || ""), (c) => c.charCodeAt(0));
  if (raw.length !== 32) throw new Error("BACKUP_MASTER_KEY missing");
  return crypto.subtle.importKey("raw", raw, "AES-GCM", false, ["encrypt", "decrypt"]);
}

async function backupKeyFor(acc, env) {
  const mk = await masterKey(env);
  const b64 = (u) => btoa(String.fromCharCode(...u));
  if (acc.backup_key_enc) {
    const all = Uint8Array.from(atob(acc.backup_key_enc), (c) => c.charCodeAt(0));
    const plain = await crypto.subtle.decrypt({ name: "AES-GCM", iv: all.slice(0, 12), additionalData: new TextEncoder().encode(acc.id) }, mk, all.slice(12));
    return b64(new Uint8Array(plain));
  }
  const key = crypto.getRandomValues(new Uint8Array(32));
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const enc = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv, additionalData: new TextEncoder().encode(acc.id) }, mk, key));
  const stored = new Uint8Array(12 + enc.length);
  stored.set(iv); stored.set(enc, 12);
  // Only set it if no other phone set one at the same moment, then read back the winner.
  await env.DB.prepare("UPDATE accounts SET backup_key_enc = ? WHERE id = ? AND backup_key_enc IS NULL").bind(b64(stored), acc.id).run();
  const fresh = await env.DB.prepare("SELECT * FROM accounts WHERE id = ?").bind(acc.id).first();
  return fresh.backup_key_enc === b64(stored) ? b64(key) : backupKeyFor(fresh, env);
}

// ---- Cloud backup ---------------------------------------------------------------------------
// The app encrypts every file on the phone before sending it, and names files by a keyed hash,
// so this server only ever sees random-looking bytes and names. It can't read chats or pictures.
const BACKUP_NAME = /^(manifest|[a-f0-9]{64})$/;
const BACKUP_MAX_FILE = 10 * 1024 * 1024;

const backupKey = (acc, name) => `${acc.id}/${name}`;
const quota = (env) => Number(env.BACKUP_QUOTA_MB || 1024) * 1024 * 1024;
const plusActive = (acc) => acc.plan === "plus" && acc.plan_until > now();
const canUpload = (acc, env) => env.BACKUP_PLUS_ONLY === "false" || plusActive(acc);

async function backupList(acc, env) {
  const files = [];
  let cursor;
  do {
    const page = await env.BACKUPS.list({ prefix: `${acc.id}/`, cursor });
    for (const o of page.objects) files.push({ name: o.key.slice(acc.id.length + 1), size: o.size, updated: Math.floor(o.uploaded.getTime() / 1000) });
    cursor = page.truncated ? page.cursor : undefined;
  } while (cursor);
  return json({ files, used: acc.backup_bytes, quota: quota(env), can_upload: canUpload(acc, env) });
}

async function backupPut(req, acc, env, name) {
  if (!canUpload(acc, env)) return fail(402, "no_plus", "Cloud backup comes with Plus.");
  const size = Number(req.headers.get("content-length") || 0);
  if (!size || size > BACKUP_MAX_FILE) return fail(413, "request_too_large", "That file is too big to back up.");
  const old = await env.BACKUPS.head(backupKey(acc, name));
  const used = acc.backup_bytes - (old?.size || 0) + size;
  if (used > quota(env)) return fail(413, "quota", "Your cloud backup is full.");
  const body = await req.arrayBuffer();
  if (body.byteLength !== size) return fail(400, "invalid_request_error", "Upload didn't arrive whole.");
  await env.BACKUPS.put(backupKey(acc, name), body);
  await env.DB.prepare("UPDATE accounts SET backup_bytes = MAX(0, backup_bytes + ?) WHERE id = ?").bind(size - (old?.size || 0), acc.id).run();
  return json({ ok: true, used });
}

async function backupGet(acc, env, name) {
  const o = await env.BACKUPS.get(backupKey(acc, name));
  if (!o) return fail(404, "not_found", "Not in your backup.");
  return new Response(o.body, { headers: { "content-type": "application/octet-stream", "content-length": String(o.size) } });
}

async function backupDelete(acc, env, name) {
  const old = await env.BACKUPS.head(backupKey(acc, name));
  if (old) {
    await env.BACKUPS.delete(backupKey(acc, name));
    await env.DB.prepare("UPDATE accounts SET backup_bytes = MAX(0, backup_bytes - ?) WHERE id = ?").bind(old.size, acc.id).run();
  }
  return json({ ok: true });
}

/**
 * Stops a Stripe Plus subscription, so deleting the account or buying Plus again also stops its payments.
 * Throws if Stripe can't be reached, so nothing goes on while it would still charge.
 */
async function stopStripePlus(acc, env) {
  if (!acc.stripe_subscription || !env.STRIPE_SECRET_KEY) return;
  try {
    await stripeApi(env, "DELETE", `subscriptions/${acc.stripe_subscription}`);
  } catch (e) {
    // Already stopped or gone is fine; anything else means it may still charge.
    const sub = await stripeApi(env, "GET", `subscriptions/${acc.stripe_subscription}`).catch((g) => (String(g.message).startsWith("stripe 404") ? { status: "canceled" } : null));
    if (!sub || !["canceled", "incomplete_expired"].includes(sub.status)) throw e;
  }
}

/** "Delete my data": the backup, the account and everything tied to it. Can't be undone. */
async function deleteAccount(acc, env) {
  await stopStripePlus(acc, env);
  if (env.BACKUPS) {
    let cursor;
    do {
      const page = await env.BACKUPS.list({ prefix: `${acc.id}/`, cursor });
      if (page.objects.length) await env.BACKUPS.delete(page.objects.map((o) => o.key));
      cursor = page.truncated ? page.cursor : undefined;
    } while (cursor);
  }
  await env.DB.batch([
    env.DB.prepare("DELETE FROM requests WHERE account_id = ?").bind(acc.id),
    env.DB.prepare("DELETE FROM play_purchases WHERE account_id = ?").bind(acc.id),
    env.DB.prepare("DELETE FROM tokens WHERE account_id = ?").bind(acc.id),
    env.DB.prepare("DELETE FROM accounts WHERE id = ?").bind(acc.id),
  ]);
  return json({ ok: true, deleted: true });
}

// ---- Public "delete my data" page (Google Play asks for a web link) --------------------------
const deletePage = (clientId, email) => `<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Delete your File Agent data</title>
<style>body{font:17px/1.6 system-ui,sans-serif;max-width:560px;margin:40px auto;padding:0 20px;background:#121212;color:#f2f2f2}
h1{font-size:26px}h2{font-size:19px;margin-top:28px}a{color:#ff8a4c}input{width:100%;padding:12px;font:16px monospace;border-radius:12px;border:1px solid #444;background:#1c1c1c;color:#f2f2f2;box-sizing:border-box}
button{margin-top:12px;padding:12px 20px;border:0;border-radius:999px;background:#ff8a4c;color:#161616;font-weight:600;font-size:16px}
.note{color:#b3b3b3;font-size:15px}.out{margin-top:16px;font-weight:600}</style>
${clientId ? '<script src="https://accounts.google.com/gsi/client" async></script>' : ""}</head><body>
<h1>Delete your File Agent data</h1>
<p class="note">This deletes your File Agent account, messages left, Plus link and cloud backup, straight away. It can't be undone. Chats on your phone stay on your phone. To stop paying, cancel the subscription in the Google Play Store too.</p>
<h2>In the app</h2>
<p>Settings, then Privacy, then <b>Delete my data</b>.</p>
${clientId ? `<h2>With your Google account</h2>
<p>Sign in with the Google account you use in File Agent.</p>
<div id="g_id_onload" data-client_id="${clientId}" data-callback="onGoogle" data-auto_prompt="false"></div>
<div class="g_id_signin" data-type="standard" data-text="continue_with" data-theme="filled_black" data-shape="pill"></div>
<div class="out" id="gout"></div>` : ""}
${email ? `<h2>With your email</h2>
<p>Used an email code to sign in? Get a new code and delete.</p>
<input id="e" type="email" placeholder="you@example.com" autocomplete="email"><button id="es">Send code</button>
<div id="cbox" style="display:none;margin-top:12px"><input id="c" inputmode="numeric" maxlength="6" placeholder="6-digit code"><button id="ed">Delete everything</button></div>
<div class="out" id="eout"></div>` : ""}
<h2>With your account key</h2>
<p>Not signed in to File Agent? Paste the account key from Settings, AI, Copy account key. It starts with <code>fa_</code>.</p>
<input id="k" placeholder="fa_..." autocomplete="off"><button id="b">Delete everything</button><div class="out" id="out"></div>
<script>
const say=(id,t)=>document.getElementById(id).textContent=t;
async function onGoogle(r){if(!confirm("Delete all your File Agent data? This can't be undone."))return;
const x=await fetch("/v1/delete-google",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify({id_token:r.credential})});
say("gout",x.ok?"Done. Everything is deleted.":x.status===404?"No File Agent account for this Google account.":"Something went wrong. Try again.");}
const es=document.getElementById("es");if(es){es.onclick=async()=>{const e=document.getElementById("e").value.trim();
const r=await fetch("/v1/auth/email/start",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify({email:e})});
if(r.ok){document.getElementById("cbox").style.display="block";say("eout","Code sent. Check your email.")}else{say("eout",(await r.json()).error?.message||"Couldn't send a code.")}};
document.getElementById("ed").onclick=async()=>{if(!confirm("Delete all your File Agent data? This can't be undone."))return;
const r=await fetch("/v1/delete-email",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify({email:document.getElementById("e").value.trim(),code:document.getElementById("c").value.trim()})});
say("eout",r.ok?"Done. Everything is deleted.":(await r.json()).error?.message||"Something went wrong.")};}
document.getElementById("b").onclick=async()=>{const k=document.getElementById("k").value.trim();
if(!k.startsWith("fa_")){say("out","That doesn't look like an account key.");return}
if(!confirm("Delete all your File Agent data? This can't be undone."))return;
const r=await fetch("/v1/account",{method:"DELETE",headers:{authorization:"Bearer "+k}});
say("out",r.ok?"Done. Everything is deleted.":r.status===401?"No account with that key (it may already be deleted).":"Something went wrong. Try again.");};
</script></body></html>`;

/** Web deletion with Google: for people who no longer have the app. */
async function deleteWithGoogle(req, env) {
  if (!env.GOOGLE_CLIENT_ID) return fail(503, "api_error", "Not set up yet.");
  let b;
  try { b = await req.json(); } catch { return fail(400, "invalid_request_error", "Bad request"); }
  const claims = await checkGoogleToken(env, b.id_token);
  if (!claims) return fail(401, "authentication_error", "Google sign-in didn't work.");
  const acc = await env.DB.prepare("SELECT * FROM accounts WHERE google_hash = ?").bind(await sha256("google:" + claims.sub)).first();
  if (!acc) return fail(404, "not_found", "No File Agent account for this Google account.");
  return deleteAccount(acc, env);
}

// ---- Sentry: crash reports and AI tracing ---------------------------------------------------
// On when SENTRY_DSN (a Worker secret) or SENTRY_DSN_FALLBACK (wrangler.toml) is set.
// Sent: errors (type, a cleaned-up message, the stack trace, the route) and timings of each
// request, plus one "chat" span per AI step with the model, token counts, how long it took and
// the names of the tools the AI asked for. Never sent: request bodies, headers, cookies, IP
// addresses, the account id, file or folder names, chat text or tool arguments.
const SCRUB = [
  [/\b[a-zA-Z][a-zA-Z0-9+.-]*:\/\/\S+/g, "<link>"],
  [/[\w.+-]+@[\w-]+\.[\w.-]+/g, "<email>"],
  [/"[^"]*"|(?<!\w)'[^']*'/g, "<text>"],
  [/\S*\/\S*/g, "<path>"],
  [/\b[0-9a-fA-F-]{12,}\b/g, "<id>"],
];
const scrub = (t) => SCRUB.reduce((s, [re, to]) => s.replace(re, to), String(t || "")).slice(0, 300);

/**
 * Makes a link or route safe to send: no query, backup file names become :name, and anything that
 * looks like an id or token (Stripe ids, Play purchase tokens) becomes :id.
 */
function cleanUrl(v) {
  if (typeof v !== "string" || !v.includes("/")) return v;
  return v.split(/[?#]/)[0]
    .replace(/\/v1\/backup\/[^/\s]+/g, "/v1/backup/:name")
    .replace(/\/(?=[^/\s]*\d)[^/\s]{16,}/g, "/:id");
}
const URL_KEYS = /^(url|http\.url|url\.full|url\.path|http\.target|http\.route|server\.address)$/;
function cleanData(d) {
  if (!d) return;
  for (const k of Object.keys(d)) {
    if (URL_KEYS.test(k)) d[k] = cleanUrl(d[k]);
    else if (/query|cookie|header|body|user_agent|culture|client\.address|^ip$|\.ip$|^user\./.test(k)) delete d[k];
  }
}
function cleanEvent(event) {
  if (event.transaction) event.transaction = cleanUrl(event.transaction);
  if (event.request) event.request = { method: event.request.method, url: cleanUrl(event.request.url) };
  delete event.user;
  delete event.breadcrumbs;
  delete event.extra;
  if (event.contexts) delete event.contexts.culture;
  for (const ex of event.exception?.values || []) ex.value = scrub(ex.value);
  if (event.message) event.message = scrub(event.message);
  cleanData(event.contexts?.trace?.data);
  for (const sp of event.spans || []) {
    sp.description = cleanUrl(sp.description);
    cleanData(sp.data);
  }
  return event;
}
function cleanSpan(sp) {
  sp.description = cleanUrl(sp.description);
  cleanData(sp.data);
  cleanData(sp.attributes);
  return sp;
}

const sentryOptions = (env) => ({
  dsn: env.SENTRY_DSN || env.SENTRY_DSN_FALLBACK || undefined,
  environment: "production",
  // Few requests so far, so keep every trace. Lower this if the span quota runs out.
  tracesSampleRate: 1.0,
  dataCollection: {
    userInfo: false,
    cookies: false,
    httpHeaders: false,
    httpBodies: [],
    urlQueryParams: false,
    // Chat text and tool arguments hold file and folder names: never recorded.
    genAI: { inputs: false, outputs: false },
  },
  beforeSend: cleanEvent,
  beforeSendTransaction: cleanEvent,
  beforeSendSpan: cleanSpan,
});

/**
 * Groups every AI step of one chat into a Sentry conversation. The app sends its chat id; the id
 * Sentry gets is a hash of it with the account, so chats from different people never mix and the
 * chat can't be traced back to an account. No user is set, so nothing links it to a person.
 */
async function traceConversation(req, acc) {
  const chat = (req.headers.get("x-conversation-id") || "").slice(0, 80);
  if (chat) Sentry.setConversationId("chat_" + (await sha256(`conv:${acc.id}:${chat}`)).slice(0, 32));
}

/** The "chat" span for one AI step: the model and the tool names, no text. */
function chatSpan(env, b) {
  const tools = Array.isArray(b.tools) ? b.tools.map((t) => ({ name: String(t?.name || "") })).filter((t) => t.name) : [];
  return {
    op: "gen_ai.chat",
    name: `chat ${env.MODEL}`,
    attributes: {
      "gen_ai.operation.name": "chat",
      "gen_ai.provider.name": "openrouter",
      "gen_ai.request.model": env.MODEL,
      "gen_ai.agent.name": "File Agent",
      "gen_ai.request.max_tokens": b.max_tokens,
      ...(tools.length ? { "gen_ai.tool.definitions": JSON.stringify(tools) } : {}),
    },
  };
}

/** Token counts, the stop reason and the tools the AI asked for (names only, no arguments). */
function endChatSpan(span, out) {
  const u = out.usage || {};
  const read = u.cache_read_input_tokens || 0, write = u.cache_creation_input_tokens || 0;
  const input = (u.input_tokens || 0) + read + write; // Sentry counts cached tokens inside input
  const output = u.output_tokens || 0;
  const calls = (out.content || []).filter((c) => c?.type === "tool_use")
    .map((c) => ({ type: "tool_call", id: String(c.id || ""), name: String(c.name || "") }));
  span.setAttributes({
    "gen_ai.response.model": out.model || "",
    "gen_ai.response.id": out.id || "",
    "gen_ai.response.finish_reasons": JSON.stringify([out.stop_reason || "unknown"]),
    "gen_ai.usage.input_tokens": input,
    "gen_ai.usage.cache_read.input_tokens": read,
    "gen_ai.usage.cache_creation.input_tokens": write,
    "gen_ai.usage.output_tokens": output,
    "gen_ai.usage.total_tokens": input + output,
    ...(calls.length ? { "gen_ai.output.messages": JSON.stringify([{ role: "assistant", parts: calls }]) } : {}),
  });
}

// ---- routes ---------------------------------------------------------------------------------
export default Sentry.withSentry(sentryOptions, {
  async fetch(req, env, ctx) {
    const { pathname } = new URL(req.url);
    // Names the request's trace by its route ("POST /v1/messages") instead of just "POST".
    const root = Sentry.getActiveSpan();
    if (root) Sentry.updateSpanName(Sentry.getRootSpan(root), `${req.method} ${cleanUrl(pathname)}`);
    try {
      if (req.method === "GET" && pathname === "/") return json({ name: "File Agent AI", ok: true });
      if (req.method === "GET" && pathname === "/delete") {
        return new Response(deletePage(env.GOOGLE_CLIENT_ID || "", emailOn(env)), { headers: { "content-type": "text/html; charset=utf-8", "x-frame-options": "DENY" } });
      }
      if (req.method === "GET" && pathname === "/privacy") {
        return new Response(privacyPage(env.SUPPORT_EMAIL || "rbremoveapp@gmail.com"), { headers: { "content-type": "text/html; charset=utf-8" } });
      }
      if (req.method === "POST" && pathname === "/v1/report") return await report(req, env);
      if (req.method === "POST" && pathname === "/v1/register") return await register(req, env);
      if (req.method === "POST" && pathname === "/stripe/webhook") return await stripeWebhook(req, env);
      if (req.method === "POST" && pathname === "/v1/delete-google") return await deleteWithGoogle(req, env);
      if (req.method === "POST" && pathname === "/v1/auth/email/start") return await emailStart(req, env);
      if (req.method === "POST" && pathname === "/v1/delete-email") return await deleteWithEmail(req, env);

      let acc = await accountFor(req, env);
      if (!acc) return fail(401, "authentication_error", "Sign in again in Settings.");
      acc = await playRenewal(acc, env);
      acc = await ownerPlus(acc, env);
      if (req.method === "GET" && pathname === "/v1/account") return await account(acc, env);
      if (req.method === "POST" && pathname === "/v1/messages") return await messages(req, acc, env, ctx);
      if (req.method === "POST" && pathname === "/v1/play/verify") return await playVerify(req, acc, env);
      if (req.method === "DELETE" && pathname === "/v1/account") return await deleteAccount(acc, env);
      if (req.method === "POST" && pathname === "/v1/auth/google") return await signInGoogle(req, acc, env);
      if (req.method === "POST" && pathname === "/v1/auth/signout") return await signOut(req, acc, env);
      if (req.method === "POST" && pathname === "/v1/auth/email/verify") return await emailVerify(req, acc, env);
      if (req.method === "POST" && pathname === "/v1/stripe/pay") return await stripePay(req, acc, env);
      if (req.method === "POST" && pathname === "/v1/stripe/portal") return await stripePortal(acc, env);
      if (pathname === "/v1/backup" || pathname.startsWith("/v1/backup/")) {
        if (!env.BACKUPS) return fail(503, "api_error", "Cloud backup isn't set up yet.");
        if (!signedIn(acc)) return fail(403, "sign_in", "Sign in to use cloud backup.");
        if (req.method === "GET" && pathname === "/v1/backup/key") return json({ key: await backupKeyFor(acc, env) });
        if (req.method === "GET" && pathname === "/v1/backup") return await backupList(acc, env);
        const name = pathname.slice("/v1/backup/".length);
        if (!BACKUP_NAME.test(name)) return fail(400, "invalid_request_error", "Bad file name");
        if (req.method === "PUT") return await backupPut(req, acc, env, name);
        if (req.method === "GET") return await backupGet(acc, env, name);
        if (req.method === "DELETE") return await backupDelete(acc, env, name);
      }
      return fail(404, "not_found_error", "Not found");
    } catch (e) {
      console.error(e?.stack || e); // shows in Cloudflare's logs
      Sentry.captureException(e);
      return fail(500, "api_error", "Server error. Try again.");
    }
  },
});
