"use client";

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useRef,
  useState,
  type ReactNode,
} from "react";
import type { Base, Collection, DB } from "@/lib/chdr/store";
import type {
  Alert,
  Appointment,
  AuditEntry,
  Child,
  Clinic,
  Delivery,
  Medication,
  Mother,
  Observation,
  PostpartumVisit,
  Pregnancy,
  Ultrasound,
  User,
} from "@/lib/demo/fixtures";
import type { Identity } from "@/app/session";
import {
  payloadObject,
  type CareAppointmentRecord,
  type MedicationCollectionRecord,
  type MedicationRequestRecord,
} from "@/lib/api/types";

type ClinicalData = {
  mothers: Mother[];
  pregnancies: Pregnancy[];
  children: Child[];
  appointments: Appointment[];
  observations: Observation[];
  ultrasounds: Ultrasound[];
  deliveries: Delivery[];
  postpartumVisits: PostpartumVisit[];
  medications: Medication[];
  medicationCollections: MedicationCollectionRecord[];
  clinics: Clinic[];
  weightTrend: { week: number; weight: number }[];
  registrationsByMonth: { month: string; count: number }[];
};
type Workspace = { clinical: ClinicalData; chdr: DB; alerts: Alert[]; audit: AuditEntry[] };
type Snapshot = Workspace & { users: User[] };
export type WorkspaceHealth = {
  api: string;
  iam: string;
  clinical: string;
  operations: string;
  kafka: string;
  processedEvents: number;
  pendingEvents: number;
  deadLetters: number;
};

const initial: Snapshot = {
  clinical: {
    mothers: [],
    pregnancies: [],
    children: [],
    appointments: [],
    observations: [],
    ultrasounds: [],
    deliveries: [],
    postpartumVisits: [],
    medications: [],
    medicationCollections: [],
    clinics: [],
    weightTrend: [],
    registrationsByMonth: [],
  },
  chdr: {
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
  },
  alerts: [],
  audit: [],
  users: [],
};
const childPaths: Record<Exclude<Collection, "children">, string> = {
  growth: "growth",
  vaccines: "vaccinations",
  visits: "visits",
  feeding: "feeding",
  supplements: "supplements",
  assessments: "assessments",
  dental: "dental",
  risks: "risks",
  special: "special-care",
};

export class WorkspaceApiError extends Error {
  constructor(
    message: string,
    public readonly status: number,
  ) {
    super(message);
  }
}

export async function api<T>(
  path: string,
  method: "GET" | "POST" | "PATCH" = "GET",
  body?: object,
): Promise<T> {
  const response = await fetch(`/api/v1${path}`, {
    method,
    cache: "no-store",
    ...(method !== "GET" && {
      headers: { "Content-Type": "application/json", "Idempotency-Key": crypto.randomUUID() },
      body: JSON.stringify(body ?? {}),
    }),
  });
  const data = response.status === 204 ? undefined : await response.json().catch(() => undefined);
  if (!response.ok) {
    throw new WorkspaceApiError(
      data?.message || data?.detail || "Adhya could not complete this request.",
      response.status,
    );
  }
  return data as T;
}

type WorkspaceContext = {
  data: Snapshot;
  identity: Identity;
  busy: boolean;
  fault: string;
  mutate: <T>(path: string, method: "POST" | "PATCH", body?: object) => Promise<T>;
  refresh: () => Promise<void>;
};
const Context = createContext<WorkspaceContext | null>(null);

export function WorkspaceProvider({
  children,
  identity,
}: {
  children: ReactNode;
  identity: Identity;
}) {
  const [data, setData] = useState(initial);
  const [busy, setBusy] = useState(true);
  const [fault, setFault] = useState("");
  const sequence = useRef(0);
  const role = identity.role;

  const refresh = useCallback(async () => {
    const version = ++sequence.current;
    try {
      const patientId = identity.patientId;
      const [
        workspace,
        alerts,
        accounts,
        identityAudit,
        careAppointments,
        medicationRequests,
        medicationCollections,
      ] = await Promise.all([
        api<Workspace>("/portal/summary"),
        api<Alert[]>("/alerts"),
        role === "ADMIN" ? api<User[]>("/admin/users") : Promise.resolve([]),
        role === "ADMIN" ? api<AuditEntry[]>("/admin/iam-audit") : Promise.resolve([]),
        api<CareAppointmentRecord[]>("/appointments"),
        patientId
          ? api<MedicationRequestRecord[]>(
              `/patients/${encodeURIComponent(patientId)}/medication-requests`,
            ).catch(() => [])
          : Promise.resolve([] as MedicationRequestRecord[]),
        api<MedicationCollectionRecord[]>("/medication-collections").catch(() => []),
      ]);
      if (version !== sequence.current) return;
      const audit = [...workspace.audit, ...identityAudit].sort(
        (a, b) => Date.parse(b.at) - Date.parse(a.at),
      );
      const migratedAppointments: Appointment[] = careAppointments.map((item) => ({
        id: item.id,
        patientId: item.fhir_patient_id ?? item.patientId ?? "",
        patientName: "",
        date: (item.starts_at ?? item.date ?? "").slice(0, 10),
        time: item.time ?? (item.starts_at ?? "").slice(11, 16),
        type: item.reason || item.type || "Clinic appointment",
        clinic: item.clinic ?? "Care clinic",
        provider: "Care team",
        status:
          item.status === "COMPLETED"
            ? "COMPLETED"
            : item.status === "CANCELLED"
              ? "CANCELLED"
              : item.status === "NO_SHOW"
                ? "MISSED"
                : "SCHEDULED",
      }));
      const migratedMedications: Medication[] = medicationRequests.map((item) => {
        const payload = payloadObject(item.payload);
        const collection = medicationCollections.find(
          (entry) => entry.medication_request_fhir_id === item.fhir_resource_id,
        );
        return {
          id: item.id,
          patientId: item.subject_fhir_id,
          name: String(payload["medication"] ?? "Medication"),
          dose: String(payload["dosage"] ?? "As directed"),
          frequency: String(payload["frequency"] ?? "As directed"),
          start: String(payload["start"] ?? new Date().toISOString().slice(0, 10)),
          end: String(payload["end"] ?? new Date().toISOString().slice(0, 10)),
          collected: collection?.status === "COLLECTED",
          fhirRequestId: item.fhir_resource_id,
          ...(collection?.id ? { collectionId: collection.id } : {}),
          ...(collection?.status ? { collectionStatus: collection.status } : {}),
        };
      });
      setData({
        ...workspace,
        clinical: {
          ...workspace.clinical,
          appointments: migratedAppointments.length
            ? migratedAppointments
            : workspace.clinical.appointments,
          medications: migratedMedications.length
            ? migratedMedications
            : workspace.clinical.medications,
          medicationCollections,
        },
        alerts,
        audit,
        users: accounts,
      });
      setFault("");
    } catch (error) {
      if (version !== sequence.current) return;
      if (error instanceof WorkspaceApiError && error.status === 401) {
        setData(initial);
        window.location.replace("/login");
      }
      setFault(error instanceof Error ? error.message : "Could not load the workspace.");
      throw error;
    } finally {
      if (version === sequence.current) setBusy(false);
    }
  }, [identity, role]);

  const mutate: WorkspaceContext["mutate"] = async <T,>(
    path: string,
    method: "POST" | "PATCH",
    body?: object,
  ) => {
    const changed = await api<T>(path, method, body);
    await refresh().catch(() => {
      // The command was saved. The workspace presents the refresh error and retry action.
    });
    return changed;
  };

  useEffect(() => {
    void refresh().catch(() => {});
    return () => {
      sequence.current++;
    };
  }, [refresh]);

  return (
    <Context.Provider
      value={{
        data,
        identity,
        busy,
        fault,
        mutate,
        refresh,
      }}
    >
      {children}
    </Context.Provider>
  );
}

export function useWorkspace() {
  const context = useContext(Context);
  if (!context) throw new Error("WorkspaceProvider is required");
  return context;
}

export function useChdr() {
  const { data, mutate, refresh } = useWorkspace();
  return {
    db: data.chdr,
    refresh,
    create: <C extends Collection>(
      kind: C,
      item: Omit<DB[C][number], keyof Base> & { childId?: string },
    ) =>
      mutate<DB[C][number]>(
        kind === "children"
          ? "/children"
          : `/children/${item.childId}/${childPaths[kind as Exclude<Collection, "children">]}`,
        "POST",
        item,
      ),
    correctGrowth: (childId: string, recordId: string, patch: object) =>
      mutate(`/children/${childId}/growth/${recordId}`, "PATCH", patch),
    acknowledge: (childId: string, key: string) =>
      mutate(`/children/${childId}/reminders/acknowledge`, "POST", { key }),
  };
}
