import {
  addDays,
  addMonths,
  differenceInCalendarDays,
  differenceInDays,
  differenceInMonths,
  parseISO,
} from "date-fns";
import { zScore, type Sex } from "@/lib/who/who";
import { HOME_VISITS, VACCINE_SCHEDULE, type VaccineDef } from "./schedule";
import type { AssessmentRec, ChildRec, DB, GrowthRec, VaccineRec } from "./store";
import { QUESTIONS } from "./questions";

export const today = () => new Date();
export const iso = (d: Date) => d.toISOString().slice(0, 10);
export const DAYS_PER_MONTH = 30.4375;

export function exactAge(dob: string, on: string | Date = today()) {
  const d = parseISO(dob),
    t = typeof on === "string" ? parseISO(on) : on;
  const years = Math.floor(differenceInMonths(t, d) / 12);
  const months = differenceInMonths(t, d) % 12;
  const days = differenceInDays(t, addMonths(d, years * 12 + months));
  return {
    years,
    months,
    days,
    totalDays: differenceInCalendarDays(t, d),
    totalMonths: differenceInCalendarDays(t, d) / DAYS_PER_MONTH,
  };
}

/* ---------- Growth classification (WHO cut-offs; codes follow CHDR booklet) ---------- */
export type GrowthCode = "N" | "OW" | "X" | "XX" | "O" | "NH" | "S" | "SS" | "MAM" | "SAM" | "OWW";
export const classifyWfa = (z: number | null): GrowthCode | null =>
  z == null ? null : z < -3 ? "XX" : z < -2 ? "X" : z > 2 ? "OW" : "N";
export const classifyHfa = (z: number | null): GrowthCode | null =>
  z == null ? null : z < -3 ? "SS" : z < -2 ? "S" : "NH";
export const classifyWfh = (z: number | null): GrowthCode | null =>
  z == null ? null : z < -3 ? "SAM" : z < -2 ? "MAM" : z > 2 ? "OWW" : "N";

/** WHO: recumbent length < 24 mo, standing height ≥ 24 mo; convert ±0.7 cm when method differs. */
export function adjustedLength(heightCm: number, method: GrowthRec["method"], ageDays: number) {
  if (ageDays < 731 && method === "STANDING") return heightCm + 0.7;
  if (ageDays >= 731 && method === "RECUMBENT") return heightCm - 0.7;
  return heightCm;
}

export interface Derived {
  rec: GrowthRec;
  ageDays: number;
  ageMonths: number;
  len: number | undefined;
  zWfa: number | null;
  zHfa: number | null;
  zWfh: number | null;
  zBmi: number | null;
  wfa: GrowthCode | null;
  hfa: GrowthCode | null;
  wfh: GrowthCode | null;
  faltering: boolean;
}

/** Derived classifications are computed, never stored over raw measurements. */
export function deriveGrowth(child: Pick<ChildRec, "dob" | "sex">, recs: GrowthRec[]): Derived[] {
  const sex = child.sex as Sex;
  const sorted = [...recs].sort((a, b) => a.date.localeCompare(b.date));
  const out: Derived[] = [];
  for (const rec of sorted) {
    const ageDays = differenceInCalendarDays(parseISO(rec.date), parseISO(child.dob));
    const len = rec.heightCm ? adjustedLength(rec.heightCm, rec.method, ageDays) : undefined;
    const zWfa = zScore("wfa", sex, ageDays, rec.weightKg);
    const zHfa = len ? zScore("lhfa", sex, ageDays, len) : null;
    const zWfh = len ? zScore(ageDays < 731 ? "wfl" : "wfh", sex, len, rec.weightKg) : null;
    const zBmi = len ? zScore("bmi", sex, ageDays, rec.weightKg / (len / 100) ** 2) : null;
    const prev = out[out.length - 1];
    // Growth faltering flag for PHM review: no weight gain since previous visit ≥ 14 days earlier, or WFA z-score drop > 0.67.
    const faltering =
      !!prev &&
      ageDays - prev.ageDays >= 14 &&
      (rec.weightKg <= prev.rec.weightKg ||
        (zWfa != null && prev.zWfa != null && prev.zWfa - zWfa > 0.67));
    out.push({
      rec,
      ageDays,
      ageMonths: ageDays / DAYS_PER_MONTH,
      len,
      zWfa,
      zHfa,
      zWfh,
      zBmi,
      wfa: classifyWfa(zWfa),
      hfa: classifyHfa(zHfa),
      wfh: classifyWfh(zWfh),
      faltering,
    });
  }
  return out;
}

export const growthConcern = (d: Derived) =>
  d.faltering ||
  ["X", "XX", "OW"].includes(d.wfa ?? "") ||
  ["S", "SS"].includes(d.hfa ?? "") ||
  ["MAM", "SAM", "OWW"].includes(d.wfh ?? "");

/* ---------- Validation ---------- */
export type ErrKey =
  "required" | "invalidNumber" | "futureDate" | "beforeBirth" | "outOfRange" | "duplicate";
export function validateMeasurement(
  child: Pick<ChildRec, "dob">,
  existing: GrowthRec[],
  m: { date: string; weightKg: number; heightCm?: number },
  ignoreId?: string,
) {
  const e: Partial<Record<"date" | "weightKg" | "heightCm", ErrKey>> = {};
  if (!m.date) e.date = "required";
  else if (m.date > iso(today())) e.date = "futureDate";
  else if (m.date < child.dob) e.date = "beforeBirth";
  else if (existing.some((r) => r.date === m.date && r.id !== ignoreId)) e.date = "duplicate";
  if (!Number.isFinite(m.weightKg)) e.weightKg = "invalidNumber";
  else if (m.weightKg < 0.5 || m.weightKg > 40) e.weightKg = "outOfRange";
  if (m.heightCm != null) {
    if (!Number.isFinite(m.heightCm)) e.heightCm = "invalidNumber";
    else if (m.heightCm < 35 || m.heightCm > 130) e.heightCm = "outOfRange";
  }
  return e;
}
/** Plausible outlier: |z| > 5 (WHO flags these as likely data errors). Warn, do not block. */
export const isOutlier = (d: Derived) =>
  [d.zWfa, d.zHfa, d.zWfh].some((z) => z != null && Math.abs(z) > 5);

/* ---------- Immunisation ---------- */
export type VaxStatus = "GIVEN" | "OVERDUE" | "UPCOMING" | "SCHEDULED" | "CONDITIONAL";
export interface VaxRow {
  def: VaccineDef;
  due: string | null;
  given?: VaccineRec;
  status: VaxStatus;
}
export function vaccineRows(
  child: Pick<ChildRec, "dob" | "sex" | "id">,
  given: VaccineRec[],
  now = today(),
): VaxRow[] {
  const mine = given.filter((g) => g.childId === child.id);
  const bcgScar = mine.find((g) => g.code === "BCG")?.bcgScar;
  return VACCINE_SCHEDULE.filter((d) => !d.femaleOnly || child.sex === "F").map((def) => {
    const g = mine.find((x) => x.code === def.code);
    let due: string | null = iso(addMonths(parseISO(child.dob), def.ageMonths));
    if (def.afterCode) {
      const prior = mine.find((x) => x.code === def.afterCode);
      due = prior ? iso(addMonths(parseISO(prior.date), def.ageMonths)) : null;
    }
    if (g) return { def, due, given: g, status: "GIVEN" as const };
    if (def.conditional && bcgScar !== "ABSENT")
      return { def, due, status: "CONDITIONAL" as const };
    if (!due) return { def, due, status: "SCHEDULED" as const };
    const diff = differenceInCalendarDays(parseISO(due), now);
    return { def, due, status: diff < 0 ? "OVERDUE" : diff <= 30 ? "UPCOMING" : "SCHEDULED" };
  });
}

/* ---------- Home visits ---------- */
export type VisitStatus = "COMPLETED" | "DUE" | "MISSED" | "UPCOMING";
export function visitRows(
  child: Pick<ChildRec, "dob" | "id">,
  db: Pick<DB, "visits">,
  now = today(),
) {
  const age = differenceInCalendarDays(now, parseISO(child.dob));
  return HOME_VISITS.map((w) => {
    const rec = db.visits.find((v) => v.childId === child.id && v.n === w.n);
    const status: VisitStatus = rec
      ? "COMPLETED"
      : age > w.to
        ? "MISSED"
        : age >= w.from
          ? "DUE"
          : "UPCOMING";
    return {
      ...w,
      start: iso(addDays(parseISO(child.dob), w.from)),
      end: iso(addDays(parseISO(child.dob), w.to)),
      rec,
      status,
    };
  });
}

/* ---------- Assessments ---------- */
export function assessmentSummary(a: Pick<AssessmentRec, "kind" | "slot" | "answers">) {
  const qs = QUESTIONS.filter((q) => q.kind === a.kind && q.slot === a.slot);
  const answered = qs.filter((q) => a.answers[q.id] === "YES" || a.answers[q.id] === "NO");
  const concerns = qs.filter((q) => a.answers[q.id] === q.concernIf);
  return {
    total: qs.length,
    answered: answered.length,
    unanswered: qs.length - answered.length,
    concerns,
  };
}

/* ---------- Notifications (derived, de-duplicated by stable key) ---------- */
export type NotifType =
  | "VAX_DUE"
  | "VAX_MISSED"
  | "VISIT_DUE"
  | "VISIT_MISSED"
  | "GROWTH"
  | "DEV_CONCERN"
  | "SCREEN_CONCERN"
  | "FOLLOW_UP"
  | "SUPPLEMENT_DUE"
  | "ASSESSMENT_DUE"
  | "APPOINTMENT_DUE"
  | "APPOINTMENT_MISSED";
export interface Notif {
  key: string;
  type: NotifType;
  childId: string;
  childName: string;
  appointmentId?: string;
  date: string;
  detail: string;
  recipients: ("MOTHER" | "PHM")[];
  severity: "INFO" | "WARNING" | "CRITICAL";
}

const ASSESS_SLOTS: Record<AssessmentRec["kind"], number[]> = {
  vision: [1, 2, 6, 10, 12],
  hearing: [0, 1, 4, 7, 9, 12],
  development: [2, 4, 6, 9, 12, 18, 24, 36, 48, 60],
};
export const slotsFor = (kind: AssessmentRec["kind"]) => ASSESS_SLOTS[kind];

export function notifications(db: DB, now = today()): Notif[] {
  const out: Notif[] = [];
  const nowIso = iso(now);
  for (const c of db.children) {
    const base = { childId: c.id, childName: c.name };
    for (const r of vaccineRows(c, db.vaccines, now)) {
      if (r.status === "OVERDUE")
        out.push({
          ...base,
          key: `vax-missed-${c.id}-${r.def.code}`,
          type: "VAX_MISSED",
          date: r.due!,
          detail: `${r.def.vaccine} ${r.def.dose}`,
          recipients: ["MOTHER", "PHM"],
          severity: "CRITICAL",
        });
      if (r.status === "UPCOMING")
        out.push({
          ...base,
          key: `vax-due-${c.id}-${r.def.code}`,
          type: "VAX_DUE",
          date: r.due!,
          detail: `${r.def.vaccine} ${r.def.dose}`,
          recipients: ["MOTHER", "PHM"],
          severity: "INFO",
        });
    }
    for (const v of visitRows(c, db, now)) {
      if (v.status === "DUE")
        out.push({
          ...base,
          key: `visit-due-${c.id}-${v.n}`,
          type: "VISIT_DUE",
          date: v.end,
          detail: `#${v.n}`,
          recipients: ["PHM"],
          severity: "WARNING",
        });
      if (v.status === "MISSED")
        out.push({
          ...base,
          key: `visit-missed-${c.id}-${v.n}`,
          type: "VISIT_MISSED",
          date: v.end,
          detail: `#${v.n}`,
          recipients: ["PHM"],
          severity: "CRITICAL",
        });
    }
    const g = deriveGrowth(
      c,
      db.growth.filter((x) => x.childId === c.id),
    );
    const last = g[g.length - 1];
    if (last && growthConcern(last))
      out.push({
        ...base,
        key: `growth-${last.rec.id}-${last.rec.updatedAt ?? ""}`,
        type: "GROWTH",
        date: last.rec.date,
        detail: [last.wfa, last.hfa, last.wfh, last.faltering ? "O" : null]
          .filter(Boolean)
          .join(" · "),
        recipients: ["PHM"],
        severity: "WARNING",
      });
    for (const a of db.assessments.filter((x) => x.childId === c.id)) {
      const s = assessmentSummary(a);
      if (s.concerns.length)
        out.push({
          ...base,
          key: `assess-${a.id}`,
          type: a.kind === "development" ? "DEV_CONCERN" : "SCREEN_CONCERN",
          date: a.date,
          detail: `${a.kind} · ${a.slot}m · ${s.concerns.length}`,
          recipients: ["PHM"],
          severity: "WARNING",
        });
    }
    const ageM = exactAge(c.dob, now).totalMonths;
    for (const kind of ["development", "vision", "hearing"] as const) {
      for (const slot of slotsFor(kind)) {
        if (
          ageM >= slot &&
          ageM < slot + 2 &&
          !db.assessments.some((a) => a.childId === c.id && a.kind === kind && a.slot === slot)
        )
          out.push({
            ...base,
            key: `assess-due-${c.id}-${kind}-${slot}`,
            type: "ASSESSMENT_DUE",
            date: iso(addMonths(parseISO(c.dob), slot)),
            detail: `${kind} · ${slot}m`,
            recipients: ["PHM"],
            severity: "INFO",
          });
      }
    }
    const followUps = [
      ...db.growth.filter((x) => x.childId === c.id).map((x) => x.followUp),
      ...db.assessments.filter((x) => x.childId === c.id).map((x) => x.followUp),
      ...db.special
        .filter((x) => x.childId === c.id && x.condition !== "RESOLVED")
        .map((x) => x.followObs && undefined),
      ...db.risks
        .filter((x) => x.childId === c.id && x.status !== "RESOLVED")
        .map((x) => x.followUp),
      ...db.dental.filter((x) => x.childId === c.id).map((x) => x.followUp),
    ].filter((d): d is string => !!d);
    for (const d of new Set(followUps)) {
      const diff = differenceInCalendarDays(parseISO(d), now);
      if (diff <= 7)
        out.push({
          ...base,
          key: `fu-${c.id}-${d}`,
          type: "FOLLOW_UP",
          date: d,
          detail: "Follow-up",
          recipients: ["MOTHER", "PHM"],
          severity: diff < 0 ? "CRITICAL" : "WARNING",
        });
    }
    for (const s of db.supplements.filter((x) => x.childId === c.id && x.nextDue)) {
      const diff = differenceInCalendarDays(parseISO(s.nextDue!), now);
      const done = db.supplements.some(
        (y) => y.childId === c.id && y.type === s.type && y.date >= s.nextDue!,
      );
      if (!done && diff <= 14)
        out.push({
          ...base,
          key: `supp-${s.id}`,
          type: "SUPPLEMENT_DUE",
          date: s.nextDue!,
          detail: s.type,
          recipients: ["MOTHER", "PHM"],
          severity: diff < 0 ? "CRITICAL" : "INFO",
        });
    }
  }
  void nowIso;
  return out.sort((a, b) => a.date.localeCompare(b.date));
}
