import assert from "node:assert/strict";
import { createHash, randomBytes, randomUUID } from "node:crypto";
import { readFile, writeFile } from "node:fs/promises";
import { setTimeout as wait } from "node:timers/promises";

const iam = process.env.ADHYA_TEST_IAM_URL;
const clinical = process.env.ADHYA_TEST_API_URL;
const keyFile = process.env.ADHYA_TEST_GATEWAY_KEY_FILE;
const adminPasswordFile = process.env.ADHYA_TEST_ADMIN_PASSWORD_FILE;
const adminEmail = process.env.ADHYA_TEST_ADMIN_EMAIL;
const fhir = process.env.ADHYA_TEST_FHIR_URL;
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
  { method = "GET", cookie, bearer, body, status = 200, trusted = true, key = randomUUID() } = {},
) {
  const response = await fetch(new URL(`/api/v1${path}`, service), {
    method,
    headers: {
      ...(trusted && { "X-Adhya-Gateway": gatewayKey }),
      ...(cookie && { Cookie: cookie }),
      ...(bearer && { Authorization: `Bearer ${bearer}` }),
      ...(body && { "Content-Type": "application/json", "Idempotency-Key": key }),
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

function commandId(key) {
  const digest = createHash("md5").update(key).digest();
  digest[6] = (digest[6] & 15) | 48;
  digest[8] = (digest[8] & 63) | 128;
  const hex = digest.toString("hex");
  return [
    hex.slice(0, 8),
    hex.slice(8, 12),
    hex.slice(12, 16),
    hex.slice(16, 20),
    hex.slice(20),
  ].join("-");
}

async function readFhir(path) {
  for (let attempt = 0; attempt < 24; attempt++) {
    const response = await fetch(`${fhir.replace(/\/$/, "")}/${path}`, {
      signal: AbortSignal.timeout(5000),
    });
    if (response.ok) return await response.json();
    if (response.status !== 404) assert.fail(`FHIR ${path} returned ${response.status}`);
    await wait(500);
  }
  assert.fail(`FHIR ${path} was not delivered`);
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
const correctionKey = randomUUID();
const { data: corrected } = await request(
  clinical,
  `/children/${child.id}/growth/${measurement.id}`,
  {
    method: "PATCH",
    cookie: midwife.cookie,
    key: correctionKey,
    body: {
      ...measure,
      version: measurement.version,
      weightKg: 3.3,
      reason: "Synthetic verification correction",
    },
  },
);
assert.equal(corrected.history[0].before.weightKg, 3.2);
if (fhir) {
  const provenance = await readFhir(`Provenance/prv-${commandId(correctionKey)}`);
  assert.equal(provenance.resourceType, "Provenance");
  assert.ok(provenance.target.some((target) => target.reference.startsWith("Observation/")));
}

const childPath = `/children/${child.id}`;
const { data: assessment } = await request(clinical, `${childPath}/assessments`, {
  method: "POST",
  cookie: patient.cookie,
  status: 201,
  body: {
    date: today,
    kind: "vision",
    slot: 0,
    observer: "PHM",
    status: "VERIFIED",
    followUp: today,
    answers: { sample: "YES" },
  },
});
assert.equal(assessment.observer, "PARENT");
assert.equal(assessment.status, "DRAFT");
assert.equal(assessment.followUp, undefined);
const verificationPath = `${childPath}/assessments/${assessment.id}/verify`;
await request(clinical, verificationPath, {
  method: "PATCH",
  cookie: patient.cookie,
  status: 403,
  body: { version: assessment.version, reason: "Synthetic review" },
});
await request(clinical, verificationPath, {
  method: "PATCH",
  cookie: nurse.cookie,
  status: 403,
  body: { version: assessment.version, reason: "Synthetic review" },
});
const { data: phmReview } = await request(clinical, verificationPath, {
  method: "PATCH",
  cookie: midwife.cookie,
  body: { version: assessment.version, reason: "Synthetic PHM review", referral: "REFERRED" },
});
assert.equal(phmReview.status, "VERIFIED");
assert.equal(phmReview.phmVerifiedBy, midwife.id);
const { data: doctorReview } = await request(clinical, verificationPath, {
  method: "PATCH",
  cookie: doctor.cookie,
  body: {
    version: phmReview.version,
    reason: "Synthetic medical review",
    followUp: today,
    reviewRequired: true,
  },
});
assert.equal(doctorReview.moVerifiedBy, doctor.id);
assert.equal(doctorReview.phmVerifiedBy, midwife.id);
if (fhir) {
  const audit = await request(clinical, "/admin/audit-logs", { cookie: adminCookie });
  const reviewEvent = audit.data.find(
    (entry) => entry.action === "VERIFY" && entry.resource === `assessments/${assessment.id}`,
  );
  assert.ok(reviewEvent);
  assert.equal((await readFhir(`AuditEvent/audit-${reviewEvent.id}`)).resourceType, "AuditEvent");
}

for (const item of [
  {
    collection: "risks",
    field: "status",
    body: { identified: today, code: "CHECK", description: "Synthetic risk", status: "OPEN" },
  },
  {
    collection: "special-care",
    field: "condition",
    body: {
      date: today,
      concern: "Synthetic follow-up",
      condition: "OPEN",
      reason: "Recorded baseline",
    },
  },
]) {
  const { data: entry } = await request(clinical, `${childPath}/${item.collection}`, {
    method: "POST",
    cookie: midwife.cookie,
    body: item.body,
    status: 201,
  });
  const { data: updated } = await request(clinical, `${childPath}/${item.collection}/${entry.id}`, {
    method: "PATCH",
    cookie: midwife.cookie,
    body: {
      version: entry.version,
      correctionReason: "Synthetic case closed",
      [item.field]: "RESOLVED",
    },
  });
  assert.equal(updated[item.field], "RESOLVED");
  assert.equal(updated.history[0].before[item.field], "OPEN");
  if (item.collection === "special-care") assert.equal(updated.reason, "Recorded baseline");
}

const { data: forecast } = await request(clinical, `${childPath}/vaccine-forecast`, {
  cookie: patient.cookie,
});
if (forecast.policyVersion === "synthetic-member-3-v1") {
  assert.equal(forecast.entries[0].status, "DUE");
  assert.equal(forecast.entries[1].status, "WAITING_FOR_PRIOR_DOSE");
  const { data: reminders } = await request(clinical, "/notifications/reminders", {
    cookie: patient.cookie,
  });
  assert.ok(reminders.some((entry) => entry.type === "VAX_DUE" && entry.childId === child.id));
  const { data: shot } = await request(clinical, `${childPath}/vaccinations`, {
    method: "POST",
    cookie: midwife.cookie,
    status: 201,
    body: {
      date: today,
      code: "VERIFY-DOSE-1",
      batch: "TEST",
      remarks: "Synthetic verification dose",
    },
  });
  await request(clinical, `${childPath}/vaccinations/${shot.id}`, {
    method: "PATCH",
    cookie: midwife.cookie,
    body: {
      version: shot.version,
      batch: "TEST-CORRECTED",
      correctionReason: "Corrected synthetic lot",
    },
  });
  const { data: published } = await request(clinical, `${childPath}/vaccine-forecast`, {
    method: "POST",
    cookie: midwife.cookie,
    body: {},
  });
  assert.equal(published.entries[0].status, "GIVEN");
  assert.equal(published.entries[1].status, "SCHEDULED");
  if (fhir)
    assert.equal(
      (await readFhir(`ImmunizationRecommendation/forecast-${child.id}`)).resourceType,
      "ImmunizationRecommendation",
    );
}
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
