"use client";

import { useState, type FormEvent } from "react";
import { CheckIcon } from "@phosphor-icons/react";
import { QUESTIONS } from "@/lib/chdr/questions";
import {
  DENTAL_SLOTS,
  FEEDING_SLOTS,
  HOME_VISITS,
  SUPPLEMENT_SLOTS,
  SUPPLEMENT_TYPES,
  VACCINE_SCHEDULE,
} from "@/lib/chdr/schedule";
import type { Answer, AssessmentRec, ChildRec } from "@/lib/chdr/store";
import { Drawer } from "./components";
import { useChdr, useWorkspace } from "./workspace";
import { careDate } from "./care-date";

export const entryTitles = {
  vaccines: "Record vaccination",
  visits: "Record home visit",
  feeding: "Record feeding",
  supplements: "Record supplement",
  screening: "Record screening",
  dental: "Record dental check",
  risks: "Record risk",
  special: "Record special care",
} as const;

export type EntrySection = keyof typeof entryTitles;

const yesNo = [
  ["YES", "Yes"],
  ["NO", "No"],
] as const;
const labels = {
  VITAMIN_A: "Vitamin A",
  MICRONUTRIENT: "Micronutrients",
  DEWORMING: "Deworming",
} as const;
const screeningKinds = [
  ["vision", "Vision"],
  ["hearing", "Hearing"],
  ["development", "Development"],
] as const;

function Select({
  name,
  label,
  options,
}: {
  name: string;
  label: string;
  options: readonly (readonly [string | number, string])[];
}) {
  return (
    <label>
      {label}
      <select aria-label={label} name={name} required>
        {options.map(([key, text]) => (
          <option key={key} value={key}>
            {text}
          </option>
        ))}
      </select>
    </label>
  );
}

function Text({
  name,
  label,
  required = false,
}: {
  name: string;
  label: string;
  required?: boolean;
}) {
  return (
    <label>
      {label}
      <input name={name} required={required} />
    </label>
  );
}

export function ChildEntry({
  child,
  section,
  onClose,
}: {
  child: ChildRec;
  section: EntrySection;
  onClose: () => void;
}) {
  const { db, create: insert } = useChdr();
  const { identity } = useWorkspace();
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
  const parent = identity.role === "PATIENT";
  const [screening, setScreening] = useState<AssessmentRec["kind"]>("vision");
  const [slot, setSlot] = useState(1);
  const childId = child.id;
  const doses = VACCINE_SCHEDULE.filter(
    (item) =>
      item.code !== "HPV2" &&
      item.ageMonths <= 60 &&
      (!item.femaleOnly || child.sex === "F") &&
      !db.vaccines.some((record) => record.childId === childId && record.code === item.code),
  );
  const visits = HOME_VISITS.filter(
    (item) => !db.visits.some((record) => record.childId === childId && record.n === item.n),
  );
  const screeningSlots = [
    ...new Set(QUESTIONS.filter((item) => item.kind === screening).map((item) => item.slot)),
  ];
  const questions = QUESTIONS.filter((item) => item.kind === screening && item.slot === slot);
  const dateLabel = section === "risks" ? "Date identified" : "Record date";
  const noOptions =
    (section === "vaccines" && doses.length === 0) || (section === "visits" && visits.length === 0);

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const value = (name: string) => String(form.get(name) ?? "").trim();
    const recordDate = value("date");
    const base = { childId, date: recordDate };
    const notes = value("notes");
    const followUp = value("followUp");
    setSaving(true);
    setError("");
    try {
      switch (section) {
        case "vaccines": {
          const code = value("code");
          const batch = value("batch");
          if (!batch || !doses.some((item) => item.code === code)) {
            setError("Choose a dose and enter its batch number.");
            return;
          }
          await insert("vaccines", {
            ...base,
            code,
            batch,
            officer: identity.name,
            ...(value("aefi") && { aefi: value("aefi") }),
            ...(value("scar") === "PRESENT" && { bcgScar: "PRESENT" }),
            ...(value("scar") === "ABSENT" && { bcgScar: "ABSENT" }),
            ...(notes && { remarks: notes }),
          });
          break;
        }
        case "visits": {
          const n = Number(value("visit"));
          if (!visits.some((item) => item.n === n)) {
            setError("Choose an outstanding home visit.");
            return;
          }
          await insert("visits", {
            ...base,
            n,
            skin: value("skin"),
            eyes: value("eyes"),
            cord: value("cord"),
            stool: value("stool"),
            ebf: value("ebf") === "YES" ? "YES" : "NO",
            attachment: value("attachment") === "GOOD" ? "GOOD" : "POOR",
            ...(value("temperature") && { tempC: Number(value("temperature")) }),
            ...(value("complications") && { complications: value("complications") }),
            ...(value("nextClinic") && { nextClinic: value("nextClinic") }),
            ...(value("nextEducation") && { nextEducation: value("nextEducation") }),
            ...(notes && { recommendations: notes }),
          });
          break;
        }
        case "feeding":
          await insert("feeding", {
            ...base,
            slot: value("slot"),
            ebf: value("ebf") === "YES" ? "YES" : "NO",
            cf: value("cf") === "YES" ? "YES" : "NO",
            familyFood: value("familyFood") === "YES" ? "YES" : "NO",
            ...(value("cfStartMonths") && { cfStartMonths: Number(value("cfStartMonths")) }),
            ...(value("cfStartDays") && { cfStartDays: Number(value("cfStartDays")) }),
            ...(value("bfStopYears") && { bfStopYears: Number(value("bfStopYears")) }),
            ...(value("bfStopMonths") && { bfStopMonths: Number(value("bfStopMonths")) }),
            ...(notes && { remarks: notes }),
          });
          break;
        case "supplements": {
          const type = SUPPLEMENT_TYPES.find((item) => item === value("supplement"));
          if (!type) return;
          await insert("supplements", {
            ...base,
            type,
            slotMonths: Number(value("slot")),
            worker: identity.name,
            ...(value("quantity") && { quantity: Number(value("quantity")) }),
            ...(followUp && { nextDue: followUp }),
            ...(notes && { remarks: notes }),
          });
          break;
        }
        case "screening":
          await insert("assessments", {
            ...base,
            kind: screening,
            slot,
            observer: parent ? "PARENT" : "PHM",
            status: "DRAFT",
            answers: Object.fromEntries(
              questions.map(({ id }) => {
                const answer = value(id);
                return [id, (answer === "YES" || answer === "NO" ? answer : "NA") as Answer];
              }),
            ),
            ...(notes && { remarks: notes }),
            ...(!parent && followUp && { followUp }),
          });
          break;
        case "dental":
          await insert("dental", {
            ...base,
            slotMonths: Number(value("slot")),
            teeth: Number(value("teeth")),
            condition: value("condition") === "HEALTHY" ? "HEALTHY" : "UNHEALTHY",
            ...(notes && { observations: notes }),
            ...(value("referral") && { referral: value("referral") }),
            ...(followUp && { followUp }),
          });
          break;
        case "risks":
          await insert("risks", {
            childId,
            code: value("code"),
            description: value("concern"),
            identified: recordDate,
            visitDates: value("visitDate") ? [value("visitDate")] : [],
            status:
              value("status") === "RESOLVED"
                ? "RESOLVED"
                : value("status") === "MONITORING"
                  ? "MONITORING"
                  : "OPEN",
            ...(notes && { action: notes }),
            ...(followUp && { followUp }),
            ...(value("followUpResult") && { followUpResult: value("followUpResult") }),
          });
          break;
        case "special":
          await insert("special", {
            ...base,
            concern: value("concern"),
            condition:
              value("condition") === "RESOLVED"
                ? "RESOLVED"
                : value("condition") === "IMPROVING"
                  ? "IMPROVING"
                  : "OPEN",
            officer: identity.name,
            ...(value("reason") && { reason: value("reason") }),
            ...(value("abnormal") && { abnormal: value("abnormal") }),
            ...(value("referral") && { referral: value("referral") }),
            ...(value("followObs") && { followObs: value("followObs") }),
            ...(followUp && { followUp }),
            ...(notes && { action: notes }),
          });
          break;
      }
      onClose();
    } catch (error) {
      setError(error instanceof Error ? error.message : "Couldn’t save this entry. Try again.");
    } finally {
      setSaving(false);
    }
  }

  return (
    <Drawer
      title={parent ? "Submit screening answers" : entryTitles[section]}
      description={child.name}
      onClose={onClose}
    >
      {noOptions ? (
        <p className="muted">All entries in this register have been recorded.</p>
      ) : (
        <form className="app-form" onSubmit={save}>
          <label>
            {dateLabel}
            <input
              name="date"
              type="date"
              min={child.dob}
              max={careDate()}
              defaultValue={careDate()}
              required
            />
          </label>
          {section === "vaccines" && (
            <>
              <Select
                name="code"
                label="Vaccine and dose"
                options={doses.map((item) => [item.code, `${item.vaccine} · ${item.dose}`])}
              />
              <Text name="batch" label="Batch number" required />
              <Text name="aefi" label="Recorded adverse event" />
              <label>
                BCG scar
                <select name="scar">
                  <option value="">Unspecified</option>
                  <option value="PRESENT">Present</option>
                  <option value="ABSENT">Absent</option>
                </select>
              </label>
            </>
          )}
          {section === "visits" && (
            <>
              <Select
                name="visit"
                label="Home visit"
                options={visits.map((item) => [
                  item.n,
                  `Visit ${item.n} · Days ${item.from}–${item.to}`,
                ])}
              />
              <div className="form-grid">
                <Text name="skin" label="Skin observations" />
                <Text name="eyes" label="Eye observations" />
                <Text name="cord" label="Cord observations" />
                <Text name="stool" label="Stool observations" />
                <label>
                  Temperature (°C)
                  <input name="temperature" type="number" step="0.1" />
                </label>
                <Select
                  name="attachment"
                  label="Attachment"
                  options={[
                    ["GOOD", "Good"],
                    ["POOR", "Needs review"],
                  ]}
                />
              </div>
              <Select name="ebf" label="Exclusive breastfeeding" options={yesNo} />
              <Text name="complications" label="Complications" />
              <label>
                Next clinic date
                <input name="nextClinic" type="date" />
              </label>
              <label>
                Next education date
                <input name="nextEducation" type="date" />
              </label>
            </>
          )}
          {section === "feeding" && (
            <>
              <Select
                name="slot"
                label="Age slot"
                options={FEEDING_SLOTS.map((item) => [item.id, `${item.ageMonths} months`])}
              />
              <Select name="ebf" label="Exclusive breastfeeding" options={yesNo} />
              <Select name="cf" label="Complementary feeding" options={yesNo} />
              <Select name="familyFood" label="Family foods" options={yesNo} />
              <div className="form-grid">
                <label>
                  Complementary feeding start (months)
                  <input name="cfStartMonths" type="number" min={0} max={60} />
                </label>
                <label>
                  Additional days
                  <input name="cfStartDays" type="number" min={0} max={30} />
                </label>
                <label>
                  Breastfeeding stop (years)
                  <input name="bfStopYears" type="number" min={0} max={5} />
                </label>
                <label>
                  Additional months
                  <input name="bfStopMonths" type="number" min={0} max={11} />
                </label>
              </div>
            </>
          )}
          {section === "supplements" && (
            <>
              <Select
                name="supplement"
                label="Supplement"
                options={SUPPLEMENT_TYPES.map((item) => [item, labels[item]])}
              />
              <Select
                name="slot"
                label="Age slot"
                options={SUPPLEMENT_SLOTS.map((item) => [item, `${item} months`])}
              />
              <label>
                Recorded quantity
                <input name="quantity" type="number" min="0" step="0.1" />
              </label>
            </>
          )}
          {section === "screening" && (
            <>
              <label>
                Screening type
                <select
                  value={screening}
                  onChange={(event) => {
                    const next = event.target.value as AssessmentRec["kind"];
                    setScreening(next);
                    setSlot(QUESTIONS.find((item) => item.kind === next)?.slot ?? 0);
                  }}
                >
                  {screeningKinds.map(([key, label]) => (
                    <option key={key} value={key}>
                      {label}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                Age slot
                <select value={slot} onChange={(event) => setSlot(Number(event.target.value))}>
                  {screeningSlots.map((item) => (
                    <option value={item} key={item}>
                      {item} months
                    </option>
                  ))}
                </select>
              </label>
              {questions.map((item) => (
                <Select
                  key={item.id}
                  name={item.id}
                  label={item.text}
                  options={[["NA", "Not assessed"], ...yesNo]}
                />
              ))}
            </>
          )}
          {section === "dental" && (
            <>
              <Select
                name="slot"
                label="Age slot"
                options={DENTAL_SLOTS.map((item) => [item, `${item} months`])}
              />
              <label>
                Teeth count
                <input name="teeth" type="number" min="0" max="32" defaultValue="0" required />
              </label>
              <Select
                name="condition"
                label="Condition"
                options={[
                  ["HEALTHY", "Healthy"],
                  ["UNHEALTHY", "Needs review"],
                ]}
              />
              <Text name="referral" label="Referral" />
            </>
          )}
          {section === "risks" && (
            <>
              <Text name="code" label="Risk code" required />
              <Text name="concern" label="Risk description" required />
              <Select
                name="status"
                label="Status"
                options={[
                  ["OPEN", "Open"],
                  ["MONITORING", "Monitoring"],
                  ["RESOLVED", "Resolved"],
                ]}
              />
              <label>
                Latest follow-up visit
                <input name="visitDate" type="date" max={careDate()} />
              </label>
              <Text name="followUpResult" label="Follow-up result" />
            </>
          )}
          {section === "special" && (
            <>
              <Text name="concern" label="Concern" required />
              <Text name="reason" label="Reason" />
              <Text name="abnormal" label="Finding" />
              <Text name="referral" label="Referral" />
              <Text name="followObs" label="Follow-up observations" />
              <Select
                name="condition"
                label="Condition"
                options={[
                  ["OPEN", "Open"],
                  ["IMPROVING", "Improving"],
                  ["RESOLVED", "Resolved"],
                ]}
              />
            </>
          )}
          {!parent &&
            ["supplements", "screening", "dental", "risks", "special"].includes(section) && (
              <label>
                {section === "supplements" ? "Next due" : "Follow-up date"}
                <input name="followUp" type="date" min={child.dob} />
              </label>
            )}
          <label>
            {section === "risks" || section === "special" ? "Action taken" : "Notes"}
            <textarea name="notes" rows={2} />
          </label>
          {error && (
            <p className="form-error" role="alert">
              {error}
            </p>
          )}
          <div className="form-actions">
            <button type="button" className="button secondary" onClick={onClose}>
              Cancel
            </button>
            <button type="submit" className="button primary" disabled={saving}>
              <CheckIcon />
              {saving ? "Saving…" : parent ? "Submit answers" : "Save entry"}
            </button>
          </div>
        </form>
      )}
    </Drawer>
  );
}
