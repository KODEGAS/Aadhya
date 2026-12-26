"use client";

import { useState, type FormEvent } from "react";
import { QUESTIONS } from "@/lib/chdr/questions";
import type { AssessmentRec, Base, Collection, DentalRec } from "@/lib/chdr/store";
import { Drawer, Status } from "./components";
import { useChdr } from "./workspace";

type EntryKind = Exclude<Collection, "children" | "growth">;
type Field = {
  key: string;
  label: string;
  kind?: "date" | "number" | "dates" | "textarea";
  options?: readonly string[];
  required?: boolean;
};

const yesNo = ["YES", "NO"];
const followUp: Field = { key: "followUp", label: "Follow-up date", kind: "date" };
const notes: Field = { key: "remarks", label: "Notes", kind: "textarea" };
const fields: Record<EntryKind, Field[]> = {
  vaccines: [
    { key: "date", label: "Date given", kind: "date", required: true },
    { key: "code", label: "Dose code", required: true },
    { key: "batch", label: "Batch number", required: true },
    { key: "aefi", label: "Recorded adverse event" },
    { key: "bcgScar", label: "BCG scar", options: ["PRESENT", "ABSENT"] },
    notes,
  ],
  visits: [
    { key: "date", label: "Visit date", kind: "date", required: true },
    { key: "n", label: "Visit number", kind: "number", required: true },
    ...["skin", "eyes", "cord", "stool", "complications"].map((key) => ({
      key,
      label: key.charAt(0).toUpperCase() + key.slice(1),
    })),
    { key: "tempC", label: "Temperature (°C)", kind: "number" },
    { key: "ebf", label: "Exclusive breastfeeding", options: yesNo },
    { key: "attachment", label: "Attachment", options: ["GOOD", "POOR"] },
    { key: "nextClinic", label: "Next clinic date", kind: "date" },
    { key: "nextEducation", label: "Next education date", kind: "date" },
    { key: "recommendations", label: "Recommendations", kind: "textarea" },
  ],
  feeding: [
    { key: "date", label: "Record date", kind: "date", required: true },
    { key: "slot", label: "Age slot" },
    { key: "ebf", label: "Exclusive breastfeeding", options: yesNo },
    { key: "cf", label: "Complementary feeding", options: yesNo },
    { key: "familyFood", label: "Family foods", options: yesNo },
    { key: "cfStartMonths", label: "Complementary feeding start (months)", kind: "number" },
    { key: "cfStartDays", label: "Additional days", kind: "number" },
    { key: "bfStopYears", label: "Breastfeeding stop (years)", kind: "number" },
    { key: "bfStopMonths", label: "Additional months", kind: "number" },
    notes,
  ],
  supplements: [
    { key: "date", label: "Record date", kind: "date", required: true },
    {
      key: "type",
      label: "Supplement",
      options: ["VITAMIN_A", "MICRONUTRIENT", "DEWORMING"],
      required: true,
    },
    { key: "slotMonths", label: "Age slot (months)", kind: "number", required: true },
    { key: "quantity", label: "Recorded quantity", kind: "number" },
    { key: "nextDue", label: "Next due", kind: "date" },
    notes,
  ],
  assessments: [
    { key: "date", label: "Assessment date", kind: "date", required: true },
    { key: "referral", label: "Referral", options: ["NONE", "REFERRED", "COMPLETED"] },
    followUp,
    notes,
  ],
  dental: [
    { key: "date", label: "Check date", kind: "date", required: true },
    { key: "slotMonths", label: "Age slot (months)", kind: "number", required: true },
    { key: "teeth", label: "Teeth count", kind: "number", required: true },
    { key: "condition", label: "Condition", options: ["HEALTHY", "UNHEALTHY"], required: true },
    { key: "observations", label: "Observations", kind: "textarea" },
    { key: "referral", label: "Referral" },
    followUp,
  ],
  risks: [
    { key: "identified", label: "Identified date", kind: "date", required: true },
    { key: "code", label: "Risk code", required: true },
    { key: "description", label: "Description", kind: "textarea", required: true },
    { key: "status", label: "Status", options: ["OPEN", "MONITORING", "RESOLVED"], required: true },
    { key: "visitDates", label: "Visit dates (one YYYY-MM-DD per line)", kind: "dates" },
    { key: "action", label: "Action taken", kind: "textarea" },
    followUp,
    { key: "followUpResult", label: "Follow-up result", kind: "textarea" },
  ],
  special: [
    { key: "date", label: "Record date", kind: "date", required: true },
    { key: "concern", label: "Concern", required: true },
    {
      key: "condition",
      label: "Status",
      options: ["OPEN", "IMPROVING", "RESOLVED"],
      required: true,
    },
    { key: "reason", label: "Reason" },
    { key: "abnormal", label: "Finding" },
    { key: "action", label: "Action taken" },
    { key: "referral", label: "Referral" },
    followUp,
    { key: "followObs", label: "Follow-up observations", kind: "textarea" },
  ],
};

export function ChdrReview({
  childId,
  kind,
  record,
  verify = false,
  onClose,
}: {
  childId: string;
  kind: EntryKind;
  record: Base;
  verify?: boolean;
  onClose: () => void;
}) {
  const { revise } = useChdr();
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
  const values: Record<string, unknown> = { ...record };
  const answers = kind === "assessments" ? (record as AssessmentRec).answers : undefined;
  const reviewLabel = verify ? "Verify record" : "Correct CHDR entry";
  const editable = verify
    ? fields[kind].filter((field) => ["referral", "followUp"].includes(field.key))
    : fields[kind];
  const labels = new Map(QUESTIONS.map((question) => [question.id, question.text]));

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    setSaving(true);
    const form = new FormData(event.currentTarget);
    const patch: Record<string, unknown> = {
      version: record.version,
      correctionReason: form.get("reasonForChange"),
    };
    for (const field of editable) {
      const raw = String(form.get(field.key) ?? "").trim();
      if (field.kind === "dates")
        patch[field.key] = raw
          .split(/\s*,\s*|\r?\n/)
          .map((date) => date.trim())
          .filter(Boolean);
      else if (raw) patch[field.key] = field.kind === "number" ? Number(raw) : raw;
      else if (values[field.key] != null) patch[field.key] = null;
    }
    if (answers && !verify)
      patch["answers"] = Object.fromEntries(
        Object.keys(answers).map((key) => [key, form.get(`answer-${key}`)]),
      );
    if (verify && kind === "assessments")
      patch["reviewRequired"] = form.get("reviewRequired") === "on";
    try {
      await revise(childId, kind, record.id, patch, verify);
      onClose();
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "Could not save the record.");
      setSaving(false);
    }
  }

  return (
    <Drawer
      title={reviewLabel}
      description="The previous version and reason will be retained in the audit history."
      onClose={onClose}
    >
      <form className="app-form" onSubmit={(event) => void submit(event)}>
        {answers &&
          Object.entries(answers).map(([key, answer]) => (
            <label key={key}>
              {labels.get(key) ?? key}
              {verify ? (
                <Status value={answer} />
              ) : (
                <select name={`answer-${key}`} defaultValue={answer}>
                  <option value="NA">Not assessed</option>
                  <option value="YES">Yes</option>
                  <option value="NO">No</option>
                </select>
              )}
            </label>
          ))}
        {verify && kind === "dental" && (
          <p className="muted">
            Recorded condition {(record as DentalRec).condition} · {(record as DentalRec).teeth}{" "}
            teeth
          </p>
        )}
        {editable.map((field) => {
          const before = values[field.key];
          const initial = Array.isArray(before) ? before.join("\n") : String(before ?? "");
          return (
            <label key={field.key}>
              {field.label}
              {field.options ? (
                <select name={field.key} defaultValue={initial} required={field.required}>
                  {!field.required && <option value="">Unspecified</option>}
                  {field.options.map((option) => (
                    <option key={option} value={option}>
                      {option.replaceAll("_", " ")}
                    </option>
                  ))}
                </select>
              ) : field.kind === "dates" || field.kind === "textarea" ? (
                <textarea
                  name={field.key}
                  defaultValue={initial}
                  rows={3}
                  required={field.required}
                  maxLength={600}
                />
              ) : (
                <input
                  name={field.key}
                  defaultValue={initial}
                  type={field.kind ?? "text"}
                  required={field.required}
                  {...(field.kind === "number" && {
                    step: field.key === "tempC" || field.key === "quantity" ? "any" : 1,
                  })}
                />
              )}
            </label>
          );
        })}
        {verify && kind === "assessments" && (
          <label className="checkbox">
            <input
              type="checkbox"
              name="reviewRequired"
              defaultChecked={values["reviewRequired"] === true}
            />
            Flag for care-team review
          </label>
        )}
        <label>
          Reason
          <textarea name="reasonForChange" rows={2} required maxLength={500} />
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
            {saving ? "Saving…" : reviewLabel}
          </button>
        </div>
      </form>
    </Drawer>
  );
}
