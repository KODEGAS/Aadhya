import assert from "node:assert/strict";
import { randomBytes, randomUUID } from "node:crypto";
import { readFile, writeFile } from "node:fs/promises";
import { setTimeout as wait } from "node:timers/promises";

const iam = process.env.ADHYA_TEST_IAM_URL;
const clinical = process.env.ADHYA_TEST_API_URL;
const keyFile = process.env.ADHYA_TEST_GATEWAY_KEY_FILE;
const adminPasswordFile = process.env.ADHYA_TEST_ADMIN_PASSWORD_FILE;
const adminEmail = process.env.ADHYA_TEST_ADMIN_EMAIL;
if (![iam, clinical, keyFile, adminPasswordFile, adminEmail].every(Boolean))
  throw new Error(
    "Configure the disposable workspace verification services and private credential files.",
  );

const gatewayKey = (await readFile(keyFile, "utf8")).trim();
const testPassword = () => randomBytes(24).toString("base64url");
const run = randomUUID().slice(0, 8);
const today = new Date().toISOString().slice(0, 10);

async function request(
  service,
  path,
  { method = "GET", cookie, bearer, body, status = 200, trusted = true } = {},
) {
  const response = await fetch(new URL(`/api/v1${path}`, service), {
    method,
    headers: {
      ...(trusted && { "X-Adhya-Gateway": gatewayKey }),
      ...(cookie && { Cookie: cookie }),
      ...(bearer && { Authorization: `Bearer ${bearer}` }),
      ...(body && { "Content-Type": "application/json", "Idempotency-Key": randomUUID() }),
    },
    ...(body && { body: JSON.stringify(body) }),
    redirect: "manual",
    signal: AbortSignal.timeout(20000),
  });
  assert.equal(response.status, status, `${method} ${path}`);
  return {
    data: response.status === 204 ? null : await response.json(),
    cookie: response.headers.get("set-cookie")?.split(";")[0],
  };
}

async function login(email, password) {
  const result = await request(iam, "/auth/login", { method: "POST", body: { email, password } });
  assert.match(result.cookie, /^ADHYA_SESSION=/);
  return result;
}

async function replacePassword(cookie, currentPassword, newPassword) {
  const result = await request(iam, "/auth/password", {
    method: "POST",
    cookie,
    body: { currentPassword, newPassword },
  });
  assert.equal(result.data.passwordChangeRequired, false);
  assert.notEqual(result.cookie, cookie);
  await request(iam, "/auth/session", { cookie, status: 401 });
  return result.cookie;
}

await request(clinical, "/portal/summary", { status: 401 });
await request(iam, "/auth/session", { trusted: false, status: 403 });
await request(iam, "/auth/demo-session", { method: "POST", body: { role: "admin" }, status: 404 });
const adminPassword = (await readFile(adminPasswordFile, "utf8")).trim();
const admin = await login(adminEmail, adminPassword);
let adminCookie = admin.cookie;
if (admin.data.passwordChangeRequired) {
  await request(iam, "/admin/users", { cookie: adminCookie, status: 403 });
  const next = testPassword();
  adminCookie = await replacePassword(adminCookie, adminPassword, next);
  await writeFile(adminPasswordFile, next, { mode: 0o600 });
}

async function createClinic(label) {
  const name = `Synthetic verification ${label} ${run}`;
  await request(clinical, "/admin/clinics", {
    method: "POST",
    cookie: adminCookie,
    status: 201,
    body: { name, district: "Verification", address: "Fictional address", type: "MOH clinic" },
  });
  return name;
}
const clinic = await createClinic("A");
const otherClinic = await createClinic("B");

async function account(role, assignment, patientOpd) {
  const email = `${role.toLowerCase()}-${randomUUID()}@example.test`;
  const password = testPassword();
  const { data } = await request(iam, "/admin/users", {
    method: "POST",
    cookie: adminCookie,
    status: 201,
    body: {
      email,
      name: `Synthetic ${role}`,
      role,
      clinic: assignment,
      temporaryPassword: password,
      patientOpd,
    },
  });
  const temporary = await login(email, password);
  const activePassword = testPassword();
  assert.equal(temporary.data.passwordChangeRequired, true);
  await request(clinical, "/portal/summary", { cookie: temporary.cookie, status: 403 });
  const cookie = await replacePassword(temporary.cookie, password, activePassword);
  return { id: data.id, cookie, email, password: activePassword };
}

const doctor = await account("DOCTOR", clinic);
const nurse = await account("NURSE", otherClinic);
const midwife = await account("MIDWIFE", clinic);
const opd = `VERIFY-${run}`;
const { data: mother } = await request(clinical, "/patients/mothers", {
  method: "POST",
  cookie: doctor.cookie,
  status: 201,
  body: { name: "Synthetic mother", opd, dob: "1998-01-01", district: "Verification", risk: "LOW" },
});
const { data: pregnancy } = await request(clinical, `/patients/mothers/${mother.id}/pregnancies`, {
  method: "POST",
  cookie: doctor.cookie,
  status: 201,
  body: { lmp: "2026-10-01", gravida: 1, para: 0, risk: "LOW" },
});
const { data: observation } = await request(clinical, `/pregnancies/${pregnancy.id}/observations`, {
  method: "POST",
  cookie: doctor.cookie,
  status: 201,
  body: { date: today, type: "Weight", value: "62", unit: "kg", flag: "LOW" },
});
await request(clinical, `/patients/mothers/${mother.id}`, { cookie: nurse.cookie, status: 403 });
const otherWorkspace = await request(clinical, "/portal/summary", { cookie: nurse.cookie });
assert.equal(
  otherWorkspace.data.clinical.mothers.some((row) => row.id === mother.id),
  false,
);
await request(clinical, `/fhir/Patient/${mother.id}`, { cookie: nurse.cookie, status: 403 });
const exported = await request(clinical, `/fhir/Patient/${mother.id}/$everything`, {
  cookie: doctor.cookie,
});
assert.equal(exported.data.resourceType, "Bundle");

await request(iam, "/admin/users", {
  method: "POST",
  cookie: adminCookie,
  status: 400,
  body: {
    email: `wrong-clinic-${run}@example.test`,
    name: "Synthetic invalid link",
    role: "PATIENT",
    clinic: otherClinic,
    patientOpd: opd,
    temporaryPassword: testPassword(),
  },
});
const patient = await account("PATIENT", clinic, opd);
const { data: child } = await request(clinical, "/children", {
  method: "POST",
  cookie: midwife.cookie,
  status: 201,
  body: {
    regNo: `CHDR-VERIFY-${run}`,
    name: "Synthetic child",
    sex: "F",
    dob: today,
    regDate: today,
    motherName: "Synthetic mother",
    motherAccountId: mother.id,
    birthWeightKg: 3.1,
    birthLengthCm: 50,
    address: "Fictional address",
    birthHospital: "Synthetic hospital",
    moh: "Verification",
    phmArea: "Verification",
    bfFirstHour: "YES",
    hypothyroidScreened: "NO",
  },
});
const measure = { date: today, weightKg: 3.2, heightCm: 50, method: "RECUMBENT" };
const { data: measurement } = await request(clinical, `/children/${child.id}/growth`, {
  method: "POST",
  cookie: midwife.cookie,
  status: 201,
  body: measure,
});
const { data: corrected } = await request(
  clinical,
  `/children/${child.id}/growth/${measurement.id}`,
  {
    method: "PATCH",
    cookie: midwife.cookie,
    body: {
      ...measure,
      version: measurement.version,
      weightKg: 3.3,
      reason: "Synthetic verification correction",
    },
  },
);
assert.equal(corrected.history[0].before.weightKg, 3.2);
const family = await request(clinical, "/portal/summary", { cookie: patient.cookie });
assert.deepEqual(
  family.data.clinical.mothers.map((entry) => entry.id),
  [mother.id],
);
assert.deepEqual(
  family.data.chdr.children.map((entry) => entry.id),
  [child.id],
);
assert.equal(family.data.chdr.growth[0].weightKg, 3.3);
assert.equal(family.data.chdr.growth[0].history, undefined);
await request(clinical, `/children/${child.id}/growth`, {
  method: "POST",
  cookie: patient.cookie,
  body: {},
  status: 403,
});
await request(iam, "/admin/users", { cookie: patient.cookie, status: 403 });
const platform = await request(clinical, "/portal/summary", { cookie: adminCookie });
assert.deepEqual(platform.data.clinical.mothers, []);
assert.deepEqual(platform.data.chdr.children, []);

let alert;
for (let attempt = 0; attempt < 20 && !alert; attempt++) {
  const alerts = await request(clinical, "/alerts", { cookie: doctor.cookie });
  alert = alerts.data.find((item) => item.patientId === mother.id);
  if (!alert) await wait(500);
}
assert.ok(observation.id && alert, "Kafka projected the care-team alert");
await request(clinical, `/alerts/${alert.id}/acknowledge`, {
  method: "POST",
  cookie: doctor.cookie,
  body: {},
  status: 204,
});

await request(iam, `/admin/users/${patient.id}`, {
  method: "PATCH",
  cookie: adminCookie,
  body: { enabled: false },
});
await request(clinical, "/portal/summary", { cookie: patient.cookie, status: 401 });
await request(iam, "/auth/login", {
  method: "POST",
  body: { email: patient.email, password: patient.password },
  status: 401,
});
await request(iam, "/auth/logout", { method: "POST", cookie: doctor.cookie, status: 204 });
await request(clinical, "/portal/summary", { cookie: doctor.cookie, status: 401 });

const { data: token } = await request(iam, "/auth/token", {
  method: "POST",
  body: { email: doctor.email, password: doctor.password },
});
await request(clinical, "/portal/summary", { bearer: token.access_token });
const { data: rotated } = await request(iam, "/auth/refresh", {
  method: "POST",
  body: { refresh_token: token.refresh_token },
});
await request(iam, "/auth/refresh", {
  method: "POST",
  body: { refresh_token: token.refresh_token },
  status: 401,
});
await request(clinical, "/portal/summary", { bearer: rotated.access_token, status: 401 });

console.log(
  "Verified provisioning, password rotation, access isolation, FHIR export, CHDR corrections, Kafka alerts, suspension, logout and token rotation.",
);
