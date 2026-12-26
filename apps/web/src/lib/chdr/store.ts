import { useSyncExternalStore } from "react";
import type { Notif } from "./rules";

/**
 * Browser-local persistence for CHDR records (no backend yet).
 * Append-only edits: every correction keeps the previous version in `history` plus an audit entry.
 */
export const CURRENT_PHM = { id: "phm-borella-01", name: "PHM N. Jayawardena" };
export const DEMO_MOTHER_ACCOUNT_ID = "m1";
const KEY = "adhya.chdr.v1";

export interface Base {
  version?: number;
  id: string;
  childId: string;
  createdAt: string;
  createdBy: string;
  updatedAt?: string;
  history?: { at: string; by: string; actorId?: string; reason: string; before: unknown }[];
}

export interface ChildRec extends Base {
  regNo: string;
  birthRegNo?: string;
  clinicRegNo?: string;
  pregRegNo?: string;
  name: string;
  sex: "M" | "F";
  dob: string;
  regDate: string;
  motherName: string;
  motherAge?: number;
  motherAccountId?: string;
  address: string;
  birthHospital: string;
  livingChildren?: number;
  moh: string;
  phmArea: string;
  phmId: string;
  birthWeightKg: number;
  birthLengthCm: number;
  bfFirstHour: "YES" | "NO";
  hypothyroidScreened: "YES" | "NO";
  hypothyroidResult?: string;
  specialCareReasons: string[];
  observations?: string;
}

export function isLinkedToDemoMother(child: ChildRec) {
  const account = child.motherAccountId?.trim();
  return account === DEMO_MOTHER_ACCOUNT_ID || account === "demo-mother-001";
}
export interface GrowthRec extends Base {
  date: string;
  weightKg: number;
  heightCm?: number;
  method: "RECUMBENT" | "STANDING";
  supplementDate?: string;
  intervention?: string;
  observations?: string;
  followUp?: string;
  reviewRequired?: boolean;
}
export interface VaccineRec extends Base {
  code: string;
  date: string;
  batch: string;
  aefi?: string;
  bcgScar?: "PRESENT" | "ABSENT";
  officer: string;
  remarks?: string;
}
export interface VisitRec extends Base {
  n: number;
  date: string;
  skin: string;
  eyes: string;
  cord: string;
  tempC?: number;
  ebf: "YES" | "NO";
  attachment: "GOOD" | "POOR";
  stool: string;
  complications?: string;
  nextClinic?: string;
  nextEducation?: string;
  recommendations?: string;
}
export interface FeedingRec extends Base {
  slot: string;
  date: string;
  ebf?: "YES" | "NO";
  cf?: "YES" | "NO";
  familyFood?: "YES" | "NO";
  cfStartMonths?: number;
  cfStartDays?: number;
  bfStopYears?: number;
  bfStopMonths?: number;
  remarks?: string;
}
export interface SupplementRec extends Base {
  type: "VITAMIN_A" | "MICRONUTRIENT" | "DEWORMING";
  slotMonths: number;
  date: string;
  quantity?: number;
  nextDue?: string;
  worker: string;
  remarks?: string;
}
export type Answer = "YES" | "NO" | "NA";
export interface AssessmentRec extends Base {
  kind: "vision" | "hearing" | "development";
  slot: number;
  date: string;
  observer: "PARENT" | "PHM";
  answers: Record<string, Answer>;
  status: "DRAFT" | "VERIFIED";
  phmVerified?: string;
  moVerified?: string;
  phmVerifiedAt?: string;
  moVerifiedAt?: string;
  remarks?: string;
  referral?: "NONE" | "REFERRED" | "COMPLETED";
  followUp?: string;
}
export interface DentalRec extends Base {
  slotMonths: number;
  date: string;
  teeth: number;
  condition: "HEALTHY" | "UNHEALTHY";
  status?: "DRAFT" | "VERIFIED";
  phmVerified?: string;
  observations?: string;
  referral?: string;
  followUp?: string;
}
export interface RiskRec extends Base {
  code: string;
  description: string;
  identified: string;
  visitDates: string[];
  action?: string;
  followUp?: string;
  followUpResult?: string;
  status: "OPEN" | "MONITORING" | "RESOLVED";
}
export interface SpecialRec extends Base {
  date: string;
  concern: string;
  reason?: string;
  abnormal?: string;
  action?: string;
  referral?: string;
  followObs?: string;
  followUp?: string;
  officer: string;
  condition: "OPEN" | "IMPROVING" | "RESOLVED";
}
export interface AuditRec {
  id: string;
  at: string;
  by: string;
  action: "CREATE" | "UPDATE" | "VERIFY";
  collection: string;
  recordId: string;
  childId: string;
}

export interface VaccineForecast {
  policyVersion: string | null;
  source: string | null;
  asOf: string;
  entries: {
    code: string;
    label: string;
    dose: string;
    due: string | null;
    status: "GIVEN" | "DUE" | "OVERDUE" | "SCHEDULED" | "CONDITIONAL" | "WAITING_FOR_PRIOR_DOSE";
    immunizationId: string | null;
  }[];
}

export interface DB {
  children: ChildRec[];
  growth: GrowthRec[];
  vaccines: VaccineRec[];
  visits: VisitRec[];
  feeding: FeedingRec[];
  supplements: SupplementRec[];
  assessments: AssessmentRec[];
  dental: DentalRec[];
  risks: RiskRec[];
  special: SpecialRec[];
  acks: Record<string, string>;
  audit: AuditRec[];
  forecasts?: Record<string, VaccineForecast>;
  reminders?: Notif[];
}
export type Collection = Exclude<keyof DB, "acks" | "audit" | "forecasts" | "reminders">;
type RecOf<C extends Collection> = DB[C][number];

const empty = (): DB => ({
  children: [],
  growth: [],
  vaccines: [],
  visits: [],
  feeding: [],
  supplements: [],
  assessments: [],
  dental: [],
  risks: [],
  special: [],
  acks: {},
  audit: [],
});
let db: DB = empty();
let loaded = false;
const subs = new Set<() => void>();

function load() {
  if (loaded || typeof window === "undefined") return;
  loaded = true;
  try {
    const raw = localStorage.getItem(KEY);
    if (raw) db = { ...empty(), ...JSON.parse(raw) };
  } catch {
    db = empty();
  }
}
function commit(next: DB) {
  if (typeof window !== "undefined") localStorage.setItem(KEY, JSON.stringify(next));
  db = next;
  subs.forEach((f) => f());
}
const uid = () =>
  typeof crypto !== "undefined" && "randomUUID" in crypto
    ? crypto.randomUUID()
    : Math.random().toString(36).slice(2);
const audit = (
  action: AuditRec["action"],
  collection: string,
  recordId: string,
  childId: string,
): AuditRec => ({
  id: uid(),
  at: new Date().toISOString(),
  by: CURRENT_PHM.name,
  action,
  collection,
  recordId,
  childId,
});

export function getDB(): DB {
  load();
  return db;
}
export function subscribe(f: () => void) {
  subs.add(f);
  return () => subs.delete(f);
}
const serverDB = empty();
export function useDB(): DB {
  return useSyncExternalStore(subscribe, getDB, () => serverDB);
}

export function insert<C extends Collection>(c: C, rec: NewRecord<C>): RecOf<C> {
  const [next, record] = appendRecord(getDB(), c, rec);
  commit(next);
  return record;
}

type NewRecord<C extends Collection> = Omit<
  RecOf<C>,
  "id" | "createdAt" | "createdBy" | "childId"
> &
  (C extends "children" ? { childId?: never } : { childId: string });

function appendRecord<C extends Collection>(d: DB, c: C, rec: NewRecord<C>): [DB, RecOf<C>] {
  const id = uid();
  const full = {
    ...rec,
    id,
    childId: rec.childId ?? id,
    createdAt: new Date().toISOString(),
    createdBy: CURRENT_PHM.name,
  } as Base as RecOf<C>;
  return [
    {
      ...d,
      [c]: [...(d[c] as RecOf<C>[]), full],
      audit: [...d.audit, audit("CREATE", c, id, full.childId)],
    },
    full,
  ];
}

export function update<C extends Collection>(
  c: C,
  id: string,
  patch: Partial<RecOf<C>>,
  reason: string,
) {
  const d = getDB();
  const list = d[c] as RecOf<C>[];
  const prev = list.find((r) => r.id === id);
  if (!prev) throw new Error("Record not found");
  const { history, ...before } = prev;
  const next = {
    ...prev,
    ...patch,
    updatedAt: new Date().toISOString(),
    history: [
      ...(history ?? []),
      { at: new Date().toISOString(), by: CURRENT_PHM.name, reason, before },
    ],
  } as RecOf<C>;
  commit({
    ...d,
    [c]: list.map((r) => (r.id === id ? next : r)),
    audit: [...d.audit, audit("UPDATE", c, id, prev.childId)],
  });
}

export function acknowledge(key: string) {
  const d = getDB();
  commit({ ...d, acks: { ...d.acks, [key]: new Date().toISOString() } });
}
export function resetForTests() {
  db = empty();
  loaded = true;
}

/**
 * Inserts synthetic CHDR walkthrough records once per browser profile.
 * These are fictional examples for UI demonstrations only, not clinical guidance.
 */
export function seedDemoData() {
  let next = getDB();
  const existing = next.children.find((c) => c.regNo === "DEMO-CHDR-0001");
  if (existing) return existing;

  function addDemoRecord<C extends Collection>(collection: C, input: NewRecord<C>) {
    const [updated, record] = appendRecord(next, collection, input);
    next = updated;
    return record;
  }

  const child = addDemoRecord("children", {
    regNo: "DEMO-CHDR-0001",
    birthRegNo: "DEMO-BR-2024-001",
    clinicRegNo: "DEMO-CL-001",
    name: "Senuli Perera (Demo)",
    sex: "F",
    dob: "2024-08-02",
    regDate: "2024-08-03",
    motherName: "Kamala Perera (Demo)",
    motherAge: 29,
    address: "Borella, Colombo (fictional address)",
    birthHospital: "Demo District Hospital",
    livingChildren: 1,
    moh: "Borella MOH (Demo)",
    phmArea: "Borella North (Demo)",
    phmId: CURRENT_PHM.id,
    birthWeightKg: 3.1,
    birthLengthCm: 49,
    bfFirstHour: "YES",
    hypothyroidScreened: "YES",
    hypothyroidResult: "Demo: screening recorded",
    specialCareReasons: [],
    observations: "Synthetic demonstration profile. Not a real patient.",
    motherAccountId: DEMO_MOTHER_ACCOUNT_ID,
  });

  const growthRows = [
    ["2024-08-02", 3.1, 49, "RECUMBENT"],
    ["2024-10-02", 4.9, 56, "RECUMBENT"],
    ["2024-12-02", 6.1, 61, "RECUMBENT"],
    ["2025-02-02", 7.0, 65, "RECUMBENT"],
    ["2025-05-02", 8.0, 69, "RECUMBENT"],
    ["2025-08-02", 8.8, 73, "RECUMBENT"],
    ["2026-02-02", 10.0, 80, "RECUMBENT"],
    ["2026-08-02", 11.2, 86, "STANDING"],
    ["2026-11-02", 11.7, 89, "STANDING"],
  ] as const;
  for (const [date, weightKg, heightCm, method] of growthRows) {
    addDemoRecord("growth", {
      childId: child.id,
      date,
      weightKg,
      heightCm,
      method,
      observations: "Synthetic sample measurement for chart demonstration.",
      ...(date === "2026-11-02" && { followUp: "2026-12-05" }),
    });
  }

  const vaccineRows = [
    ["BCG", "2024-08-03", "DEMO-BCG-001", "PRESENT"],
    ["PENTA1", "2024-10-03", "DEMO-PEN-101"],
    ["OPV1", "2024-10-03", "DEMO-OPV-101"],
    ["FIPV1", "2024-10-03", "DEMO-FIPV-101"],
    ["PENTA2", "2024-12-04", "DEMO-PEN-102"],
    ["OPV2", "2024-12-04", "DEMO-OPV-102"],
    ["FIPV2", "2024-12-04", "DEMO-FIPV-102"],
    ["PENTA3", "2025-02-05", "DEMO-PEN-103"],
    ["OPV3", "2025-02-05", "DEMO-OPV-103"],
    ["MMR1", "2025-05-06", "DEMO-MMR-101"],
    ["LJE", "2025-08-04", "DEMO-LJE-101"],
    ["DPT", "2026-02-10", "DEMO-DPT-101"],
    ["OPV4", "2026-02-10", "DEMO-OPV-104"],
  ] as const;
  for (const [code, date, batch, bcgScar] of vaccineRows) {
    addDemoRecord("vaccines", {
      childId: child.id,
      code,
      date,
      batch,
      officer: CURRENT_PHM.name,
      ...(bcgScar && { bcgScar }),
      remarks:
        "Synthetic vaccine entry; verify schedule against current approved national guidance.",
    });
  }

  const visits = [
    {
      n: 1,
      date: "2024-08-04",
      skin: "No visible concern (demo)",
      eyes: "Clear (demo)",
      cord: "Dry (demo)",
      tempC: 36.7,
      ebf: "YES" as const,
      attachment: "GOOD" as const,
      stool: "Normal (demo)",
      recommendations: "Routine newborn care education.",
    },
    {
      n: 2,
      date: "2024-08-10",
      skin: "No visible concern (demo)",
      eyes: "Clear (demo)",
      cord: "Healed (demo)",
      tempC: 36.8,
      ebf: "YES" as const,
      attachment: "GOOD" as const,
      stool: "Normal (demo)",
      recommendations: "Continue exclusive breastfeeding.",
    },
    {
      n: 3,
      date: "2024-08-19",
      skin: "No visible concern (demo)",
      eyes: "Clear (demo)",
      cord: "Healed (demo)",
      tempC: 36.6,
      ebf: "YES" as const,
      attachment: "GOOD" as const,
      stool: "Normal (demo)",
      recommendations: "Safe sleep and danger-sign education.",
    },
    {
      n: 4,
      date: "2024-09-13",
      skin: "No visible concern (demo)",
      eyes: "Clear (demo)",
      cord: "Healed (demo)",
      tempC: 36.7,
      ebf: "YES" as const,
      attachment: "GOOD" as const,
      stool: "Normal (demo)",
      recommendations: "Attend scheduled child welfare clinic.",
    },
  ];
  for (const visit of visits) addDemoRecord("visits", { childId: child.id, ...visit });

  for (const feeding of [
    {
      slot: "bf2m",
      date: "2024-10-02",
      ebf: "YES" as const,
      cf: "NO" as const,
      remarks: "Exclusive breastfeeding reported (demo).",
    },
    {
      slot: "bf4m",
      date: "2024-12-02",
      ebf: "YES" as const,
      cf: "NO" as const,
      remarks: "Breastfeeding continued (demo).",
    },
    {
      slot: "bf6m",
      date: "2025-02-02",
      ebf: "NO" as const,
      cf: "YES" as const,
      cfStartMonths: 6,
      remarks: "Complementary feeding introduced (demo).",
    },
    {
      slot: "ff12m",
      date: "2025-08-02",
      familyFood: "YES" as const,
      cf: "YES" as const,
      remarks: "Family foods reported (demo).",
    },
  ])
    addDemoRecord("feeding", { childId: child.id, ...feeding });

  for (const supplement of [
    {
      type: "VITAMIN_A" as const,
      slotMonths: 6,
      date: "2025-02-02",
      quantity: 1,
      nextDue: "2025-08-02",
    },
    {
      type: "VITAMIN_A" as const,
      slotMonths: 12,
      date: "2025-08-02",
      quantity: 1,
      nextDue: "2026-02-02",
    },
    {
      type: "MICRONUTRIENT" as const,
      slotMonths: 18,
      date: "2026-02-02",
      quantity: 1,
      nextDue: "2026-08-02",
    },
    {
      type: "DEWORMING" as const,
      slotMonths: 24,
      date: "2026-08-02",
      quantity: 1,
      nextDue: "2027-02-02",
    },
  ])
    addDemoRecord("supplements", {
      childId: child.id,
      ...supplement,
      worker: CURRENT_PHM.name,
      remarks:
        "Synthetic sample entry; actual eligibility and dosing require approved clinical protocol.",
    });

  addDemoRecord("assessments", {
    childId: child.id,
    kind: "vision",
    slot: 12,
    date: "2025-08-02",
    observer: "PHM",
    answers: { "vision.12m.q01": "YES", "vision.12m.q02": "YES" },
    status: "VERIFIED",
    phmVerified: CURRENT_PHM.name,
    referral: "NONE",
    remarks: "Synthetic demonstration assessment.",
  });
  addDemoRecord("assessments", {
    childId: child.id,
    kind: "hearing",
    slot: 12,
    date: "2025-08-02",
    observer: "PHM",
    answers: { "hearing.12m.q01": "YES", "hearing.12m.q02": "YES" },
    status: "VERIFIED",
    phmVerified: CURRENT_PHM.name,
    referral: "NONE",
    remarks: "Synthetic demonstration assessment.",
  });
  addDemoRecord("assessments", {
    childId: child.id,
    kind: "development",
    slot: 24,
    date: "2026-08-02",
    observer: "PHM",
    answers: {
      "development.24m.q01": "NO",
      "development.24m.q02": "NO",
      "development.24m.q03": "NO",
      "development.24m.q04": "NO",
      "development.24m.q05": "NO",
      "development.24m.q06": "NO",
    },
    status: "VERIFIED",
    phmVerified: CURRENT_PHM.name,
    referral: "NONE",
    remarks: "Synthetic demonstration assessment; not a diagnosis.",
  });

  addDemoRecord("dental", {
    childId: child.id,
    slotMonths: 24,
    date: "2026-08-02",
    teeth: 16,
    condition: "HEALTHY",
    phmVerified: CURRENT_PHM.name,
    observations: "Sample oral health observation; no visible concern recorded.",
    followUp: "2027-02-02",
  });

  addDemoRecord("risks", {
    childId: child.id,
    code: "HOUSEHOLD_WATER",
    description: "Demo scenario: household drinking-water storage requires a safety discussion.",
    identified: "2026-08-02",
    visitDates: ["2026-08-02", "2026-09-02"],
    action: "Discuss safe water storage and hand hygiene.",
    followUp: "2026-12-05",
    followUpResult: "Pending demo follow-up",
    status: "MONITORING",
  });
  addDemoRecord("special", {
    childId: child.id,
    date: "2026-08-02",
    concern: "Demo: additional nutrition counselling follow-up",
    reason: "Synthetic example for special-care workflow",
    action: "Routine PHM counselling review",
    followObs: "Demo follow-up planned for 5 December 2026.",
    officer: CURRENT_PHM.name,
    condition: "IMPROVING",
  });

  commit(next);
  return child;
}
