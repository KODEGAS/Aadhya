export type ApiProblem = { message?: string; detail?: string; requestId?: string };

export type CareAppointmentRecord = {
  id: string;
  fhir_patient_id?: string;
  patientId?: string;
  starts_at?: string;
  date?: string;
  time?: string;
  reason?: string | null;
  type?: string;
  status: string;
  clinic?: string;
};

export type MedicationRequestRecord = {
  id: string;
  fhir_resource_id: string;
  subject_fhir_id: string;
  status: string;
  payload: string | Record<string, unknown>;
};

export type MedicationCollectionRecord = {
  id: string;
  medication_request_fhir_id: string;
  medication_dispense_fhir_id?: string | null;
  fhir_patient_id: string;
  status: "BOOKED" | "READY" | "COLLECTED" | "CANCELLED";
  slot_start: string;
  slot_end: string;
};

export function payloadObject(payload: string | Record<string, unknown>): Record<string, unknown> {
  if (typeof payload !== "string") return payload;
  try {
    const parsed: unknown = JSON.parse(payload);
    return parsed && typeof parsed === "object" ? (parsed as Record<string, unknown>) : {};
  } catch {
    return {};
  }
}
