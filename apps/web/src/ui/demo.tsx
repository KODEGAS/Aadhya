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
import type { Portal } from "./navigation";

export type ViewState = "ready" | "loading" | "empty" | "error";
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
  clinics: Clinic[];
  weightTrend: { week: number; weight: number }[];
  registrationsByMonth: { month: string; count: number }[];
};
type Workspace = { clinical: ClinicalData; chdr: DB; alerts: Alert[]; audit: AuditEntry[] };
type Identity = User & { patientId: string | null; persona: Portal | null };
type Snapshot = Workspace & { users: User[] };
export type DemoHealth = {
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
const rolePortal = {
  PATIENT: "mother",
  DOCTOR: "clinical",
  NURSE: "clinical",
  MIDWIFE: "midwife",
  ADMIN: "admin",
  SYSTEM: null,
} as const;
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

export class DemoApiError extends Error {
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
    throw new DemoApiError(
      data?.message || data?.detail || "The demo service could not complete this request.",
      response.status,
    );
  }
  return data as T;
}

type DemoContext = {
  data: Snapshot;
  identity: Identity | null;
  portal: Portal | null;
  busy: boolean;
  fault: string;
  state: ViewState;
  setState: (state: ViewState) => void;
  initialize: (startOnMother: boolean) => Promise<void>;
  switchPortal: (portal: Portal) => Promise<boolean>;
  mutate: <T>(path: string, method: "POST" | "PATCH", body?: object) => Promise<T>;
  refresh: () => Promise<void>;
};
const Context = createContext<DemoContext | null>(null);

export function DemoProvider({ children }: { children: ReactNode }) {
  const [data, setData] = useState(initial);
  const [identity, setIdentity] = useState<Identity | null>(null);
  const [state, setState] = useState<ViewState>("ready");
  const [busy, setBusy] = useState(true);
  const [fault, setFault] = useState("");
  const sequence = useRef(0);
  const session = useRef<Identity | null>(null);
  const switching = useRef(false);

  const load = useCallback(async (account: Identity, version: number) => {
    const [workspace, accounts, identityAudit] = await Promise.all([
      api<Workspace>("/demo/workspace"),
      account.role === "ADMIN" ? api<User[]>("/admin/users") : Promise.resolve([]),
      account.role === "ADMIN" ? api<AuditEntry[]>("/admin/iam-audit") : Promise.resolve([]),
    ]);
    if (version !== sequence.current) return;
    const audit = [...workspace.audit, ...identityAudit].sort(
      (a, b) => Date.parse(b.at) - Date.parse(a.at),
    );
    setData({ ...workspace, audit, users: accounts });
  }, []);

  const switchPortal = useCallback(
    async (role: Portal) => {
      if (switching.current) return false;
      switching.current = true;
      const version = ++sequence.current;
      setBusy(true);
      setFault("");
      setState("ready");
      try {
        const next = await api<Identity>("/auth/demo-session", "POST", { role });
        session.current = next;
        setIdentity(next);
        setData(initial);
        await load(next, version);
        return true;
      } catch (error) {
        setFault(error instanceof Error ? error.message : "Could not open this workspace.");
        return false;
      } finally {
        switching.current = false;
        if (version === sequence.current) setBusy(false);
      }
    },
    [load],
  );

  const initialize = useCallback(
    async (startOnMother: boolean) => {
      if (switching.current) return;
      const version = ++sequence.current;
      setBusy(true);
      setFault("");
      try {
        const current = await api<Identity>("/auth/session");
        if (version !== sequence.current) return;
        session.current = current;
        setIdentity(current);
        await load(current, version);
      } catch (error) {
        if (version !== sequence.current) return;
        if (error instanceof DemoApiError && error.status === 401) {
          session.current = null;
          setIdentity(null);
          setData(initial);
          if (startOnMother) await switchPortal("mother");
        } else setFault(error instanceof Error ? error.message : "The demo is unavailable.");
      } finally {
        if (version === sequence.current) setBusy(false);
      }
    },
    [load, switchPortal],
  );

  const refresh = useCallback(async () => {
    const current = session.current;
    if (!current || switching.current) return;
    try {
      await load(current, ++sequence.current);
      setFault("");
    } catch (error) {
      if (error instanceof DemoApiError && error.status === 401) {
        session.current = null;
        setIdentity(null);
        setData(initial);
      }
      throw error;
    }
  }, [load]);

  const mutate: DemoContext["mutate"] = async <T,>(
    path: string,
    method: "POST" | "PATCH",
    body?: object,
  ) => {
    const changed = await api<T>(path, method, body);
    await refresh();
    return changed;
  };

  useEffect(() => {
    if (!identity || !["DOCTOR", "NURSE", "MIDWIFE", "PATIENT"].includes(identity.role) || busy)
      return;
    const stream = new EventSource("/api/v1/notifications/stream");
    stream.addEventListener("alerts", (event: MessageEvent<string>) => {
      try {
        const alerts = JSON.parse(event.data) as Alert[];
        setData((snapshot) => ({ ...snapshot, alerts }));
      } catch {
        /* A later stream event or refresh can recover the view. */
      }
    });
    return () => stream.close();
  }, [identity, busy]);

  return (
    <Context.Provider
      value={{
        data,
        identity,
        portal: identity ? rolePortal[identity.role] : null,
        busy,
        fault,
        state,
        setState,
        initialize,
        switchPortal,
        mutate,
        refresh,
      }}
    >
      {children}
    </Context.Provider>
  );
}

export function useDemo() {
  const context = useContext(Context);
  if (!context) throw new Error("DemoProvider is required");
  return context;
}

export function useChdr() {
  const { data, mutate, refresh } = useDemo();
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
