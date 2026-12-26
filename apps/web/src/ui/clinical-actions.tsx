"use client";

import { useState, type FormEvent } from "react";
import { PlusIcon } from "@phosphor-icons/react";
import { Drawer } from "./components";
import { useWorkspace } from "./workspace";

import { careDate } from "./care-date";
type Field = {
  name: string;
  label: string;
  type?: "text" | "number" | "date" | "time";
  options?: string[];
  value?: string;
  optional?: boolean;
};
const recordDate: Field = { name: "date", label: "Record date", type: "date" };
const risk: Field = { name: "risk", label: "Review status", options: ["LOW", "MODERATE", "HIGH"] };
const actions = {
  mother: {
    label: "Register mother",
    fields: [
      { name: "name", label: "Synthetic full name" },
      { name: "opd", label: "OPD number" },
      { name: "dob", label: "Date of birth", type: "date" },
      { name: "phone", label: "Contact number", optional: true },
      { name: "district", label: "District" },
      {
        name: "bloodGroup",
        label: "Blood group",
        options: ["A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-"],
      },
      { name: "midwife", label: "Assigned midwife", value: "N. Jayawardena" },
      risk,
    ],
  },
  pregnancy: {
    label: "Record pregnancy",
    fields: [
      { name: "lmp", label: "Last menstrual period", type: "date" },
      { name: "gravida", label: "Gravida", type: "number", value: "1" },
      { name: "para", label: "Para", type: "number", value: "0" },
      risk,
      { name: "riskFactors", label: "Risk factors", optional: true },
    ],
  },
  observations: {
    label: "Record observation",
    fields: [
      recordDate,
      {
        name: "type",
        label: "Observation type",
        options: ["Weight", "Blood pressure", "Height", "Glucose", "Other"],
      },
      { name: "value", label: "Recorded value" },
      { name: "unit", label: "Unit" },
      { name: "loinc", label: "LOINC code", optional: true },
      { name: "flag", label: "Review flag", options: ["", "HIGH", "LOW"], optional: true },
    ],
  },
  ultrasound: {
    label: "Record ultrasound",
    fields: [
      recordDate,
      { name: "type", label: "Scan type", options: ["Dating", "Anomaly", "Growth", "Doppler"] },
      { name: "gaWeeks", label: "Gestation in weeks", type: "number" },
      { name: "heartRate", label: "Recorded fetal heart rate", type: "number" },
      { name: "efwGrams", label: "Estimated fetal weight (g)", type: "number", optional: true },
      { name: "presentation", label: "Presentation", optional: true },
      { name: "placenta", label: "Placenta", optional: true },
      { name: "liquor", label: "Liquor / AFI", optional: true },
      { name: "findings", label: "Synthetic findings", optional: true },
    ],
  },
  delivery: {
    label: "Record delivery",
    fields: [
      recordDate,
      { name: "time", label: "Delivery time", type: "time", value: "09:00" },
      { name: "gaWeeks", label: "Gestation in weeks", type: "number" },
      { name: "facility", label: "Facility" },
      {
        name: "mode",
        label: "Mode",
        options: [
          "Spontaneous vaginal",
          "Assisted vaginal",
          "Elective C-section",
          "Emergency C-section",
        ],
      },
      { name: "bloodLossMl", label: "Recorded blood loss (mL)", type: "number" },
      { name: "complications", label: "Recorded complications", optional: true },
      { name: "babyName", label: "Synthetic newborn name", optional: true },
      { name: "babySex", label: "Newborn sex", options: ["F", "M"] },
      { name: "babyWeight", label: "Birth weight (kg)", type: "number" },
      { name: "apgar1", label: "APGAR at 1 minute", type: "number" },
      { name: "apgar5", label: "APGAR at 5 minutes", type: "number" },
    ],
  },
  postpartum: {
    label: "Record postpartum visit",
    fields: [
      recordDate,
      { name: "dayAfterBirth", label: "Days after birth", type: "number" },
      { name: "bp", label: "Recorded blood pressure" },
      { name: "temperatureC", label: "Temperature (°C)", type: "number" },
      { name: "uterus", label: "Uterus findings" },
      { name: "lochia", label: "Lochia findings" },
      {
        name: "breastfeeding",
        label: "Breastfeeding",
        options: ["Exclusive", "Mixed", "Not breastfeeding"],
      },
      { name: "epds", label: "Recorded EPDS score", type: "number" },
      { name: "contraception", label: "Family planning note", optional: true },
    ],
  },
  reschedule: {
    label: "Reschedule visit",
    fields: [recordDate, { name: "time", label: "Time", type: "time", value: "09:00" }],
  },
  appointment: {
    label: "Schedule visit",
    fields: [
      recordDate,
      { name: "time", label: "Time", type: "time", value: "09:00" },
      { name: "type", label: "Visit type" },
      { name: "provider", label: "Care provider" },
    ],
  },
  medication: {
    label: "Record prescription",
    fields: [
      { name: "name", label: "Synthetic medicine name" },
      { name: "dose", label: "Recorded dose" },
      { name: "frequency", label: "Recorded frequency" },
      { name: "start", label: "Start", type: "date" },
      { name: "end", label: "End", type: "date" },
    ],
  },
} satisfies Record<string, { label: string; fields: Field[] }>;
type Kind = keyof typeof actions;

export function ClinicalAction({
  kind,
  patientId,
  pregnancyId,
  appointmentId,
}: {
  kind: Kind;
  patientId?: string;
  pregnancyId?: string;
  appointmentId?: string;
}) {
  const { mutate, data, identity } = useWorkspace();
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const action = actions[kind];

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const input = new FormData(event.currentTarget);
    const body: Record<string, unknown> = {};
    for (const field of action.fields as Field[]) {
      const value = String(input.get(field.name) ?? "").trim();
      if (value) body[field.name] = field.type === "number" ? Number(value) : value;
    }
    if (patientId) body["patientId"] = patientId;
    let path: string;
    switch (kind) {
      case "mother":
        path = "/patients/mothers";
        break;
      case "pregnancy":
        path = `/patients/mothers/${patientId}/pregnancies`;
        body["riskFactors"] = String(body["riskFactors"] ?? "")
          .split(",")
          .map((value) => value.trim())
          .filter(Boolean);
        break;
      case "appointment":
      case "reschedule": {
        if (identity.preview) {
          path = "/appointments";
          break;
        }
        const start = new Date(String(body["date"]) + "T" + String(body["time"]) + ":00+05:30");
        if (Number.isNaN(start.getTime())) {
          setError("Select a valid appointment date and time.");
          return;
        }
        const patient = data.clinical.mothers.find((item) => item.id === patientId);
        if (kind === "appointment" && !patient?.fhirPatientId) {
          setError("This patient?s clinical record is unavailable.");
          return;
        }
        path =
          kind === "appointment"
            ? "/appointments"
            : ["/appointments", appointmentId, "reschedule"].join("/");
        body["fhirPatientId"] = patient?.fhirPatientId;
        body["startsAt"] = start.toISOString();
        body["endsAt"] = new Date(start.getTime() + 30 * 60_000).toISOString();
        body["reason"] = body["type"];
        break;
      }
      case "medication":
        path = identity.preview ? "/medications" : `/patients/${patientId}/medication-requests`;
        body["medication"] = body["name"];
        body["dosage"] = body["dose"];
        body["pregnancyId"] = pregnancyId;
        break;
      default:
        path = `/pregnancies/${pregnancyId}/${kind === "ultrasound" ? "ultrasounds" : kind === "postpartum" ? "postpartum-visits" : kind}`;
        if (kind === "delivery") {
          body["baby"] = {
            name: body["babyName"],
            sex: body["babySex"],
            weightKg: body["babyWeight"],
            apgar1: body["apgar1"],
            apgar5: body["apgar5"],
          };
          body["complications"] = String(body["complications"] ?? "")
            .split(",")
            .map((value) => value.trim())
            .filter(Boolean);
        }
    }
    setBusy(true);
    setError("");
    try {
      await mutate(path, "POST", body);
      setOpen(false);
    } catch (error) {
      setError(error instanceof Error ? error.message : "Could not save the record.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <button
        className="button secondary"
        onClick={() => {
          setError("");
          setOpen(true);
        }}
      >
        <PlusIcon />
        {action.label}
      </button>
      {open && (
        <Drawer
          title={action.label}
          description="Review the details before saving to the clinical record."
          onClose={() => {
            if (!busy) setOpen(false);
          }}
        >
          <form className="app-form" onSubmit={save}>
            {(action.fields as Field[]).map((field) => (
              <label key={field.name}>
                {field.label}
                {field.options ? (
                  <select name={field.name} aria-label={field.label} required={!field.optional}>
                    {field.options.map((value) => (
                      <option key={value} value={value}>
                        {value || "None"}
                      </option>
                    ))}
                  </select>
                ) : (
                  <input
                    name={field.name}
                    type={field.type ?? "text"}
                    defaultValue={
                      field.value ??
                      (field.type === "date" && ["date", "start"].includes(field.name)
                        ? careDate()
                        : undefined)
                    }
                    required={!field.optional}
                    {...(field.type === "number" && { step: "any", min: 0 })}
                  />
                )}
              </label>
            ))}
            {error && (
              <p role="alert" className="form-error">
                {error}
              </p>
            )}
            <div className="form-actions">
              <button className="button primary" type="submit" disabled={busy}>
                {busy ? "Saving…" : "Save record"}
              </button>
            </div>
          </form>
        </Drawer>
      )}
    </>
  );
}
