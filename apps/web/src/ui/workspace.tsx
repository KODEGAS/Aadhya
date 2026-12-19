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
import { type CareAppointmentRecord, type MedicationCollectionRecord } from "@/lib/api/types";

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
    public readonly requestId?: string,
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
      response.headers.get("x-request-id") ?? undefined,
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
      const preview = identity.preview;
      const [
        workspace,
        alerts,
        accounts,
        identityAudit,
        opsAudit,
        careAppointments,
        medicationCollections,
        reminderState,
      ] = await Promise.all([
        api<Workspace>("/portal/summary"),
        api<Alert[]>("/alerts"),
        role === "ADMIN" ? api<User[]>("/admin/users") : Promise.resolve([]),
        role === "ADMIN" ? api<AuditEntry[]>("/admin/iam-audit") : Promise.resolve([]),
        role === "ADMIN" && !preview ? api<AuditEntry[]>("/admin/audit-logs") : Promise.resolve([]),
        !preview && role !== "ADMIN"
          ? api<CareAppointmentRecord[]>("/appointments")
          : Promise.resolve([]),
        !preview && role !== "ADMIN"
          ? api<MedicationCollectionRecord[]>("/medication-collections")
          : Promise.resolve([]),
        !preview && role !== "ADMIN"
          ? api<Pick<DB, "reminders" | "acks">>("/notifications/reminders")
          : Promise.resolve(null),
      ]);
      if (version !== sequence.current) return;
      const audit = [...workspace.audit, ...identityAudit, ...opsAudit].sort(
        (a, b) => Date.parse(b.at) - Date.parse(a.at),
      );
      const migratedAppointments: Appointment[] = careAppointments.map((item) => {
        const mother = workspace.clinical.mothers.find(
          (entry) => entry.fhirPatientId === item.fhir_patient_id,
        );
        const starts = new Date(item.starts_at ?? "");
        const localTime = new Intl.DateTimeFormat("en-GB", {
          timeZone: "Asia/Colombo",
          hour: "2-digit",
          minute: "2-digit",
          hourCycle: "h23",
        });
        const localDate = new Intl.DateTimeFormat("sv-SE", {
          timeZone: "Asia/Colombo",
          year: "numeric",
          month: "2-digit",
          day: "2-digit",
        });
        return {
          id: item.id,
          patientId: mother?.id ?? item.fhir_patient_id ?? "",
          patientName: mother?.name ?? "",
          date: Number.isNaN(starts.getTime()) ? "" : localDate.format(starts),
          time: Number.isNaN(starts.getTime()) ? "" : localTime.format(starts),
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
        };
      });
      const migratedMedications: Medication[] = workspace.clinical.medications.map((item) => {
        const collection = medicationCollections.find(
          (entry) => entry.medication_request_fhir_id === item.fhirRequestId,
        );
        return {
          ...item,
          collected: collection?.status === "COLLECTED",
          ...(collection
            ? { collectionId: collection.id, collectionStatus: collection.status }
            : {}),
        };
      });
      setData({
        ...workspace,
        clinical: {
          ...workspace.clinical,
          appointments: preview ? workspace.clinical.appointments : migratedAppointments,
          medications: preview ? workspace.clinical.medications : migratedMedications,
          medicationCollections,
        },
        chdr: reminderState
          ? {
              ...workspace.chdr,
              reminders: [...(workspace.chdr.reminders ?? []), ...(reminderState.reminders ?? [])],
              acks: reminderState.acks,
            }
          : workspace.chdr,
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
      const message = error instanceof Error ? error.message : "Could not load the workspace.";
      setFault(
        error instanceof WorkspaceApiError && error.requestId
          ? `${message} Request ID ${error.requestId}.`
          : message,
      );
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
      // Invalidate the latest refresh, including requests started after this effect.
      // eslint-disable-next-line react-hooks/exhaustive-deps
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
    revise: (
      childId: string,
      kind: Exclude<Collection, "children">,
      recordId: string,
      patch: object,
      verification = false,
    ) =>
      mutate(
        `/children/${childId}/${childPaths[kind]}/${recordId}${verification ? "/verify" : ""}`,
        "PATCH",
        patch,
      ),
    publishForecast: (childId: string) => mutate(`/children/${childId}/vaccine-forecast`, "POST"),
    acknowledge: (childId: string, key: string, appointmentId?: string) =>
      mutate(
        appointmentId
          ? `/appointments/${appointmentId}/reminders/acknowledge`
          : `/children/${childId}/reminders/acknowledge`,
        "POST",
        { key },
      ),
  };
}
