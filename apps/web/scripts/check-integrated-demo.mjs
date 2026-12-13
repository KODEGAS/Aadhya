import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { setTimeout as wait } from "node:timers/promises";

const base = process.env.ADHYA_DEMO_URL ?? "http://127.0.0.1:3000";
const origin = new URL(base).origin;
const api = `${base}/api/v1`;

function eventIdForCommand(key) {
  // Match the API's UUID.nameUUIDFromBytes mapping for an idempotency key.
  const bytes = createHash("md5").update(key).digest();
  bytes[6] = (bytes[6] & 0x0f) | 0x30;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  const hex = bytes.toString("hex");
  return [
    hex.slice(0, 8),
    hex.slice(8, 12),
    hex.slice(12, 16),
    hex.slice(16, 20),
    hex.slice(20),
  ].join("-");
}

async function request(
  path,
  { method = "GET", body, cookie, token, key, withOrigin = true, status = 200 } = {},
) {
  const response = await fetch(api + path, {
    method,
    headers: {
      ...(withOrigin && { Origin: origin }),
      ...(cookie && { Cookie: cookie }),
      ...(token && { Authorization: `Bearer ${token}` }),
      ...(key && { "Idempotency-Key": key }),
      ...(body !== undefined && { "Content-Type": "application/json" }),
    },
    ...(body !== undefined && { body: JSON.stringify(body) }),
    redirect: "manual",
    signal: AbortSignal.timeout(22000),
  });
  const text = await response.text();
  assert.equal(response.status, status, `${method} ${path}: ${text.slice(0, 280)}`);
  return {
    data: text ? JSON.parse(text) : null,
    cookie: response.headers.get("set-cookie")?.split(";")[0],
  };
}

async function account(role) {
  const { cookie } = await request("/auth/demo-session", { method: "POST", body: { role } });
  assert.match(cookie, /^ADHYA_DEMO=/);
  return cookie;
}

await request("/auth/session", { status: 401 });
await request("/demo/workspace", { status: 401 });
await request("/auth/demo-session", {
  method: "POST",
  body: { role: "admin" },
  withOrigin: false,
  status: 403,
});

const mother = await account("mother");
const start = (await request("/demo/workspace", { cookie: mother })).data;
assert.deepEqual(
  start.clinical.mothers.map((patient) => patient.id),
  ["m1"],
);
await request("/patients/mothers/m2", { cookie: mother, status: 403 });
await request("/admin/users", { cookie: mother, status: 403 });

const midwife = await account("midwife");
const suffix = crypto.randomUUID().slice(0, 8);
const childInput = {
  regNo: `CHECK-${suffix}`,
  name: "Synthetic verification child",
  sex: "F",
  dob: "2025-06-01",
  regDate: "2026-11-04",
  motherName: "Demo caregiver",
  motherAccountId: "m1",
  address: "Synthetic address",
  birthHospital: "Demo hospital",
  moh: "Borella",
  phmArea: "Borella",
  birthWeightKg: 3.1,
  birthLengthCm: 50,
  bfFirstHour: "YES",
  hypothyroidScreened: "NO",
  specialCareReasons: [],
};
const childOptions = {
  method: "POST",
  status: 201,
  cookie: midwife,
  body: childInput,
  key: crypto.randomUUID(),
};
const child = (await request("/children", childOptions)).data;
assert.equal((await request("/children", childOptions)).data.id, child.id);
await request("/children", {
  ...childOptions,
  body: { ...childInput, name: "Different payload" },
  status: 409,
});
const growth = (
  await request(`/children/${child.id}/growth`, {
    method: "POST",
    status: 201,
    cookie: midwife,
    body: { date: "2026-11-03", weightKg: 10.1, heightCm: 78, method: "RECUMBENT" },
  })
).data;
const correction = (
  await request(`/children/${child.id}/growth/${growth.id}`, {
    method: "PATCH",
    cookie: midwife,
    body: {
      date: growth.date,
      weightKg: 10.2,
      heightCm: 78,
      method: "RECUMBENT",
      version: growth.version,
      reason: "Synthetic transcription check",
    },
  })
).data;
assert.equal(correction.history[0].before.weightKg, 10.1);
await request(`/children/${child.id}/growth/${growth.id}`, {
  method: "PATCH",
  cookie: midwife,
  status: 409,
  body: {
    date: growth.date,
    weightKg: 10.3,
    method: "RECUMBENT",
    version: growth.version,
    reason: "Stale form",
  },
});
const secondMother = await account("mother");
const shared = (await request(`/children/${child.id}/growth`, { cookie: secondMother })).data;
assert.equal(shared[0].weightKg, 10.2);
await request(`/children/${child.id}/growth`, {
  cookie: secondMother,
  method: "POST",
  body: {},
  status: 403,
});

const clinical = await account("clinical");
const exported = (await request("/fhir/Patient/m1/$everything", { cookie: clinical })).data;
assert.equal(exported.resourceType, "Bundle");
assert.ok(exported.entry.some(({ resource }) => resource.id === "mother-m1"));
const appointment = (
  await request("/appointments", {
    method: "POST",
    status: 201,
    cookie: clinical,
    body: {
      patientId: "m1",
      date: "2026-11-06",
      time: "09:00",
      type: "Synthetic verification visit",
      provider: "Demo clinician",
    },
  })
).data;
assert.equal(
  (
    await request(`/appointments/${appointment.id}`, {
      method: "PATCH",
      cookie: clinical,
      body: { status: "COMPLETED" },
    })
  ).data.status,
  "COMPLETED",
);
const medication = (
  await request("/medications", {
    method: "POST",
    status: 201,
    cookie: clinical,
    body: {
      patientId: "m1",
      name: "Synthetic verification item",
      dose: "Demo dose",
      frequency: "Demo frequency",
      start: "2026-11-04",
      end: "2026-11-10",
    },
  })
).data;
await request(`/medications/${medication.id}/collection`, {
  method: "PATCH",
  cookie: clinical,
  body: { collected: true },
});
assert.equal(
  (await request(`/medications/${medication.id}/collection`, { cookie: mother })).data.collected,
  true,
);
const observationKey = crypto.randomUUID();
const verificationAlertId = eventIdForCommand(observationKey);
const observation = (
  await request("/pregnancies/p1/observations", {
    cookie: clinical,
    method: "POST",
    status: 201,
    key: observationKey,
    body: {
      date: "2026-11-04",
      type: "Synthetic verification observation",
      value: "10",
      unit: "demo",
      flag: "HIGH",
    },
  })
).data;
let alert;
const alertDeadline = Date.now() + 65_000;
while (!alert && Date.now() < alertDeadline) {
  await wait(750);
  alert = (await request("/alerts", { cookie: clinical })).data.find(
    (entry) =>
      entry.id === verificationAlertId &&
      entry.patientId === "m1" &&
      entry.title === "Observation marked for review" &&
      !entry.acknowledged,
  );
}
assert.ok(alert, "Kafka consumer did not create the demo review alert.");
await request(`/alerts/${alert.id}/acknowledge`, {
  cookie: clinical,
  method: "POST",
  body: {},
  status: 204,
});

const admin = await account("admin");
await request("/fhir/Patient/m1", { cookie: admin, status: 403 });
const added = (
  await request("/admin/users", {
    cookie: admin,
    method: "POST",
    status: 201,
    body: {
      name: "Synthetic verification account",
      email: `check-${suffix}@demo.adhya.test`,
      role: "NURSE",
      clinic: "Borella MOH Clinic",
    },
  })
).data;
assert.equal(
  (
    await request(`/admin/users/${added.id}`, {
      cookie: admin,
      method: "PATCH",
      body: { enabled: false },
    })
  ).data.status,
  "SUSPENDED",
);
assert.equal(
  (
    await request(`/admin/users/${added.id}`, {
      cookie: admin,
      method: "PATCH",
      body: { enabled: true },
    })
  ).data.status,
  "ACTIVE",
);
const health = (await request("/admin/health", { cookie: admin })).data;
assert.ok(health.processedEvents > 0);
const audit = (await request("/admin/audit-logs", { cookie: admin })).data;
assert.ok(
  audit.some((row) => row.resource === `observations/${observation.id}` && row.action === "CREATE"),
);
assert.ok(audit.some((row) => row.resource === "mothers/m2" && row.outcome === "DENIED"));

if (process.env.ADHYA_DEMO_PASSWORD) {
  const jwt = (
    await request("/auth/login", {
      method: "POST",
      body: {
        email: "mother@demo.adhya.test",
        password: process.env.ADHYA_DEMO_PASSWORD,
      },
    })
  ).data;
  const { data: jwks } = await request("/auth/jwks");
  assert.ok(jwks.keys.some((key) => key.kty === "RSA" && !key.d));
  await request("/demo/workspace", { token: jwt.access_token });
  const renewed = (
    await request("/auth/refresh", { method: "POST", body: { refresh_token: jwt.refresh_token } })
  ).data;
  assert.notEqual(renewed.refresh_token, jwt.refresh_token);
  await request("/auth/refresh", {
    method: "POST",
    body: { refresh_token: jwt.refresh_token },
    status: 401,
  });
  await request("/demo/workspace", { token: renewed.access_token, status: 401 });
  console.log("Signed JWT, refresh rotation and reuse revocation passed.");
}
console.log(
  "Integrated demo checks passed for persistence, clinic and family access, FHIR export, Kafka and audit.",
);
