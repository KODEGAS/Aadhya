import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { readFile, writeFile } from "node:fs/promises";
import { setTimeout as wait } from "node:timers/promises";

const base = new URL(process.env.ADHYA_TEST_WEB_URL ?? "http://localhost:3000");
const adminEmail = process.env.ADHYA_TEST_ADMIN_EMAIL;
const adminPasswordFile = process.env.ADHYA_TEST_ADMIN_PASSWORD_FILE;
if (!["127.0.0.1", "localhost"].includes(base.hostname) || !adminEmail || !adminPasswordFile)
  throw new Error(
    "Use a disposable loopback workspace and its private test administrator password file.",
  );

const run = randomUUID().slice(0, 8);
const today = new Intl.DateTimeFormat("sv-SE", {
  dateStyle: "short",
  timeZone: "Asia/Colombo",
}).format(new Date());
const password = () => "Synthetic-" + randomUUID();

async function api(path, { cookie, method = "GET", body, status = 200, key = randomUUID() } = {}) {
  const response = await fetch(new URL("/api/v1" + path, base), {
    method,
    headers: {
      ...(cookie && { Cookie: cookie }),
      ...(method !== "GET" && {
        Origin: base.origin,
        "Content-Type": "application/json",
        "Idempotency-Key": key,
      }),
    },
    ...(method !== "GET" && { body: JSON.stringify(body ?? {}) }),
    redirect: "manual",
    signal: AbortSignal.timeout(25_000),
  });
  const data = response.status === 204 ? null : await response.json();
  assert.equal(
    response.status,
    status,
    `${method} ${path}: ${data?.message ?? data?.detail ?? ""}`,
  );
  return { data, cookie: response.headers.get("set-cookie")?.split(";")[0] };
}

const login = (email, value) =>
  api("/auth/login", { method: "POST", body: { email, password: value } });
async function changePassword(cookie, currentPassword, newPassword) {
  const changed = await api("/auth/password", {
    cookie,
    method: "POST",
    body: { currentPassword, newPassword },
  });
  assert.ok(changed.cookie?.startsWith("ADHYA_SESSION="));
  return changed.cookie;
}

await api("/portal/summary", { status: 401 });
await api("/auth/token", { method: "POST", status: 404 });
const initial = (await readFile(adminPasswordFile, "utf8")).trim();
const admin = await login(adminEmail, initial);
let adminCookie = admin.cookie;
if (admin.data.passwordChangeRequired) {
  const next = password();
  adminCookie = await changePassword(adminCookie, initial, next);
  await writeFile(adminPasswordFile, next);
}

async function clinic(suffix) {
  const name = `Synthetic clinic ${run} ${suffix}`;
  await api("/admin/clinics", {
    cookie: adminCookie,
    method: "POST",
    status: 201,
    body: {
      name,
      district: "Synthetic district",
      type: "MOH clinic",
      address: "Fictional address",
    },
  });
  return name;
}

const assigned = await clinic("A");
const unrelated = await clinic("B");
async function account(role, clinic, patientOpd) {
  const email = `${role.toLowerCase()}-${randomUUID()}@example.test`;
  const temporaryPassword = password();
  await api("/admin/users", {
    cookie: adminCookie,
    method: "POST",
    status: 201,
    body: { name: `Synthetic ${role}`, email, role, clinic, temporaryPassword, patientOpd },
  });
  const temporary = await login(email, temporaryPassword);
  const activePassword = password();
  return {
    email,
    password: activePassword,
    cookie: await changePassword(temporary.cookie, temporaryPassword, activePassword),
  };
}

const doctor = await account("DOCTOR", assigned);
const midwife = await account("MIDWIFE", assigned);
const other = await account("DOCTOR", unrelated);
const opd = `M3-${run}`;
const { data: mother } = await api("/patients/mothers", {
  cookie: doctor.cookie,
  method: "POST",
  status: 201,
  body: {
    name: "Synthetic mother",
    dob: "1993-01-01",
    opd,
    risk: "LOW",
    district: "Synthetic district",
  },
});
await api(`/patients/mothers/${mother.id}`, { cookie: other.cookie, status: 403 });
const patient = await account("PATIENT", assigned, opd);
const { data: pregnancy } = await api(`/patients/mothers/${mother.id}/pregnancies`, {
  cookie: doctor.cookie,
  method: "POST",
  status: 201,
  body: { lmp: "2025-01-01", gravida: 1, para: 0, risk: "LOW", riskFactors: [] },
});
const episode = `/pregnancies/${pregnancy.id}`;
await api(episode + "/observations", {
  cookie: doctor.cookie,
  method: "POST",
  status: 201,
  body: { type: "Weight", date: today, value: "63", unit: "kg", flag: "LOW" },
});
await api(episode + "/ultrasounds", {
  cookie: doctor.cookie,
  method: "POST",
  status: 201,
  body: { date: today, type: "Growth", findings: "Synthetic verification" },
});
const { data: delivery } = await api(episode + "/delivery", {
  cookie: doctor.cookie,
  method: "POST",
  status: 201,
  body: {
    date: today,
    facility: assigned,
    mode: "VAGINAL",
    baby: { name: "Synthetic newborn", sex: "F", weightKg: 3.1 },
  },
});
const child = delivery.data.childId;
const childPath = `/children/${child}`;
const { data: registered } = await api("/children", {
  cookie: midwife.cookie,
  method: "POST",
  status: 201,
  body: {
    existingChildId: child,
    motherId: mother.id,
    name: "Synthetic newborn",
    dob: today,
    sex: "F",
    regNo: `CHDR-${run}`,
  },
});
assert.equal(registered.id, child);
assert.equal(registered.pregnancyId, pregnancy.id);
await api(childPath + "/overview", { cookie: patient.cookie });
await api(childPath + "/overview", { cookie: other.cookie, status: 403 });
const { data: growth } = await api(childPath + "/growth", {
  cookie: midwife.cookie,
  method: "POST",
  status: 201,
  body: { date: today, weightKg: 3.1, heightCm: 50, method: "RECUMBENT" },
});
const corrected = await api(childPath + "/growth/" + growth.id, {
  cookie: midwife.cookie,
  method: "PATCH",
  body: { version: growth.version, weightKg: 3.2, correctionReason: "Synthetic correction" },
});
assert.equal(corrected.data.history[0].before.weightKg, 3.1);
await api(childPath + "/growth/" + growth.id, {
  cookie: midwife.cookie,
  method: "PATCH",
  status: 409,
  body: { version: growth.version, weightKg: 3.3, correctionReason: "Stale test update" },
});
const familyGrowth = await api(childPath + "/growth", { cookie: patient.cookie });
assert.equal(familyGrowth.data[0].history, undefined);
const { data: assessment } = await api(childPath + "/assessments", {
  cookie: patient.cookie,
  method: "POST",
  status: 201,
  body: { date: today, kind: "vision", slot: 0, answers: { example: "YES" } },
});
const verifyPath = childPath + "/assessments/" + assessment.id + "/verify";
const review = {
  version: assessment.version,
  reason: "Synthetic PHM review",
  referral: "REFERRED",
  followUp: today,
};
await api(verifyPath, { cookie: patient.cookie, method: "PATCH", body: review, status: 403 });
assert.equal(
  (await api(verifyPath, { cookie: midwife.cookie, method: "PATCH", body: review })).data.status,
  "VERIFIED",
);
const vaccineForecast = (await api(childPath + "/vaccine-forecast", { cookie: midwife.cookie }))
  .data;
if (vaccineForecast.policyVersion === "synthetic-member-3-v1") {
  await api(childPath + "/vaccine-forecast", { cookie: midwife.cookie, method: "POST" });
  const reminders = (await api("/notifications/reminders", { cookie: midwife.cookie })).data
    .reminders;
  const eligible = reminders.find((item) => item.childId === child && item.type === "VAX_DUE");
  assert.ok(eligible);
  await api(childPath + "/reminders/acknowledge", {
    cookie: midwife.cookie,
    method: "POST",
    status: 204,
    body: { key: eligible.key },
  });
  assert.ok(
    (await api("/notifications/reminders", { cookie: midwife.cookie })).data.acks[eligible.key],
  );
  await api(childPath + "/vaccinations", {
    cookie: midwife.cookie,
    method: "POST",
    status: 201,
    body: { date: today, code: "VERIFY-DOSE-1", batch: "SYNTHETIC-BATCH" },
  });
  const updatedForecast = (await api(childPath + "/vaccine-forecast", { cookie: patient.cookie }))
    .data;
  assert.equal(
    updatedForecast.entries.find((item) => item.code === "VERIFY-DOSE-1").status,
    "GIVEN",
  );
}

for (const [section, entry] of [
  ["visits", { n: 1, nextClinic: today }],
  ["feeding", { slot: "example", ebf: "YES", cf: "NO", familyFood: "NO" }],
  ["supplements", { type: "VITAMIN_A", slotMonths: 0, quantity: 1, nextDue: today }],
  ["dental", { slotMonths: 0, teeth: 0, condition: "HEALTHY" }],
  [
    "risks",
    { identified: today, code: "SYNTHETIC", description: "Test follow-up", status: "OPEN" },
  ],
  ["special-care", { concern: "Test follow-up", condition: "OPEN", reason: "Synthetic note" }],
]) {
  const sectionPath = childPath + "/" + section;
  const { data: saved } = await api(sectionPath, {
    cookie: midwife.cookie,
    method: "POST",
    status: 201,
    body: { date: today, ...entry },
  });
  const list = await api(sectionPath, { cookie: midwife.cookie });
  assert.ok(
    list.data.some((item) => item.id === saved.id),
    `${section} is persisted`,
  );
}

const patientFHIR = mother.fhirReference.split("/")[1];
const window = { startsAt: `${today}T09:00:00+05:30`, endsAt: `${today}T09:30:00+05:30` };
await api("/appointments", {
  cookie: other.cookie,
  method: "POST",
  status: 403,
  body: { fhirPatientId: patientFHIR, ...window },
});
const { data: appointment } = await api("/appointments", {
  cookie: doctor.cookie,
  method: "POST",
  status: 201,
  body: { fhirPatientId: patientFHIR, reason: "Synthetic visit", ...window },
});
await api(`/appointments/${appointment.id}/reschedule`, {
  cookie: doctor.cookie,
  method: "POST",
  body: { startsAt: `${today}T10:00:00+05:30`, endsAt: `${today}T10:30:00+05:30` },
});
assert.equal((await api("/appointments", { cookie: patient.cookie })).data[0].id, appointment.id);
assert.equal(
  (await api(`/appointments/${appointment.id}/complete`, { cookie: doctor.cookie, method: "POST" }))
    .data.status,
  "COMPLETED",
);
const { data: prescription } = await api(`/patients/${mother.id}/medication-requests`, {
  cookie: doctor.cookie,
  method: "POST",
  status: 201,
  body: {
    medication: "Synthetic item",
    dosage: "Test only",
    frequency: "Test only",
    start: today,
    end: today,
  },
});
const { data: collection } = await api("/medication-collections", {
  cookie: patient.cookie,
  method: "POST",
  status: 201,
  body: {
    fhirPatientId: patientFHIR,
    medicationRequestFhirId: prescription.fhir_resource_id,
    slotStart: window.startsAt,
    slotEnd: window.endsAt,
  },
});
const collectPath = `/medication-collections/${collection.id}/collect`;
await api(collectPath, { cookie: patient.cookie, method: "POST", status: 403 });
assert.equal(
  (await api(collectPath, { cookie: doctor.cookie, method: "POST" })).data.status,
  "COLLECTED",
);

await api(`/fhir/Patient/${mother.id}/$everything`, { cookie: other.cookie, status: 403 });
const { data: exported } = await api(`/fhir/Patient/${mother.id}/$everything`, {
  cookie: patient.cookie,
});
assert.equal(exported.resourceType, "Bundle");
assert.ok(
  exported.entry.some(
    ({ resource }) =>
      resource.resourceType === "Encounter" &&
      resource.appointment?.some(
        ({ reference }) => reference === "Appointment/" + appointment.fhir_appointment_id,
      ),
  ),
);
assert.ok(
  (await api("/admin/audit-logs", { cookie: adminCookie })).data.some(
    (item) => item.action === "MEDICATION_COLLECTION",
  ),
);
await api("/admin/audit-logs", { cookie: patient.cookie, status: 403 });
let alert;
for (let attempt = 0; attempt < 25 && !alert; attempt++) {
  const result = await api("/alerts", { cookie: doctor.cookie });
  alert = result.data.find((item) => item.patientId === patientFHIR);
  if (!alert) await wait(400);
}
assert.ok(alert, "Kafka delivered the operational review alert");
await api(`/alerts/${alert.id}/acknowledge`, {
  cookie: doctor.cookie,
  method: "POST",
  status: 204,
});
assert.ok(
  (await api("/portal/summary", { cookie: patient.cookie })).data.chdr.children.some(
    (item) => item.id === child,
  ),
);
console.log(
  "Verified synthetic IAM, maternal-to-child linkage, CHDR, appointments, medicine collection, reminders, audit and Kafka through the extracted gateway.",
);
