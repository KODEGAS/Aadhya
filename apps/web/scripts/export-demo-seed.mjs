import { writeFile } from "node:fs/promises";
import * as fixtures from "../src/lib/demo/fixtures.ts";
import { getDB, seedDemoData } from "../src/lib/chdr/store.ts";

const destination = process.argv[2];
if (!destination) throw new Error("Pass the destination for the synthetic seed JSON.");

const originalChild = seedDemoData();
const chdr = getDB();
const patient = fixtures.children.find((child) => child.id === "c1");
if (!patient) throw new Error("The demo child fixture is missing.");
const collections = [
  "children",
  "growth",
  "vaccines",
  "visits",
  "feeding",
  "supplements",
  "assessments",
  "dental",
  "risks",
  "special",
];
const clinical = Object.fromEntries(
  [
    "mothers",
    "pregnancies",
    "observations",
    "ultrasounds",
    "postpartumVisits",
    "appointments",
    "medications",
    "clinics",
  ].map((key) => [key, fixtures[key]]),
);
clinical.deliveries = fixtures.deliveries.map((delivery) => ({
  ...delivery,
  id: delivery.pregnancyId,
}));
const demoPregnancy = fixtures.pregnancies.find(
  (row) => row.motherId === "m1" && row.status === "ACTIVE",
);
if (demoPregnancy) {
  for (const { week, weight } of fixtures.weightTrend) {
    const recorded = new Date(demoPregnancy.lmp);
    recorded.setUTCDate(recorded.getUTCDate() + week * 7);
    const date = recorded.toISOString().slice(0, 10);
    if (
      clinical.observations.some(
        (row) => row.pregnancyId === demoPregnancy.id && row.type === "Weight" && row.date === date,
      )
    )
      continue;
    clinical.observations.push({
      id: `seed-weight-w${week}`,
      pregnancyId: demoPregnancy.id,
      date,
      type: "Weight",
      value: String(weight),
      unit: "kg",
      loinc: "29463-7",
      recordedBy: "Synthetic demo seed",
    });
  }
}
for (const kind of collections) {
  clinical[kind] = chdr[kind].map((record, index) => ({
    ...record,
    id: record.id === originalChild.id ? patient.id : `${kind}-sample-${index + 1}`,
    childId: patient.id,
    createdAt: "2026-11-04T00:00:00Z",
    ...(kind === "children" ? { motherId: patient.motherId, pregnancyId: "p0" } : {}),
  }));
}
await writeFile(
  destination,
  JSON.stringify({
    clinical,
    alerts: fixtures.alerts,
    registrationsByMonth: fixtures.registrationsByMonth,
  }),
  "utf8",
);
