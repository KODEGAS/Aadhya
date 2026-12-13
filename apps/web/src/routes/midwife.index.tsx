import { createFileRoute, Link } from "@tanstack/react-router";
import {
  Activity,
  AlertTriangle,
  Baby,
  CalendarClock,
  ClipboardCheck,
  Syringe,
} from "lucide-react";
import { PageHeader, Panel, StatCard, StatusBadge } from "@/components/layout/app-shell";
import {
  notifications,
  vaccineRows,
  visitRows,
  deriveGrowth,
  growthConcern,
} from "@/lib/chdr/rules";
import { seedDemoData, useDB } from "@/lib/chdr/store";
import { translate } from "@/lib/chdr/locales/labels";
import { useState } from "react";

export const Route = createFileRoute("/midwife/")({ component: Dashboard });

function Dashboard() {
  const db = useDB();
  const [language, setLanguage] = useState<"en" | "si" | "ta">("en");
  const [seedError, setSeedError] = useState(false);
  const t = (key: string) => translate(key, language);
  const notices = notifications(db);
  const highConcern = db.children.filter((c) => {
    const rows = deriveGrowth(
      c,
      db.growth.filter((g) => g.childId === c.id),
    );
    return rows.length > 0 && growthConcern(rows[rows.length - 1]!);
  }).length;
  const overdue = db.children.reduce(
    (n, c) => n + vaccineRows(c, db.vaccines).filter((v) => v.status === "OVERDUE").length,
    0,
  );
  const dueVisits = db.children.reduce(
    (n, c) =>
      n + visitRows(c, db).filter((v) => v.status === "DUE" || v.status === "MISSED").length,
    0,
  );
  return (
    <>
      <PageHeader
        title={t("dashboard")}
        subtitle={t("midwife")}
        actions={
          <div className="flex gap-1 rounded-lg border p-1">
            {(["en", "si", "ta"] as const).map((l) => (
              <button
                key={l}
                onClick={() => setLanguage(l)}
                className={`rounded px-3 py-1 text-sm ${language === l ? "bg-primary text-primary-foreground" : "text-muted-foreground"}`}
              >
                {l.toUpperCase()}
              </button>
            ))}
          </div>
        }
      />
      <div className="mb-6 rounded-xl border border-warning/30 bg-warning-soft p-3 text-sm text-warning">
        {t("privacy")}
      </div>
      <div className="mb-6 grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <StatCard
          icon={Baby}
          label={t("children")}
          value={db.children.length}
          hint="Registered in this browser"
        />
        <StatCard icon={AlertTriangle} label="Growth reviews" value={highConcern} tone="warning" />
        <StatCard icon={Syringe} label="Overdue vaccines" value={overdue} tone="critical" />
        <StatCard
          icon={CalendarClock}
          label="Home visits due / missed"
          value={dueVisits}
          tone="info"
        />
      </div>
      <div className="grid gap-6 lg:grid-cols-2">
        <Panel title="Quick actions">
          <div className="grid gap-3 sm:grid-cols-2">
            {!db.children.some((child) => child.regNo === "DEMO-CHDR-0001") && (
              <button
                type="button"
                onClick={() => {
                  try {
                    seedDemoData();
                    setSeedError(false);
                  } catch {
                    setSeedError(true);
                  }
                }}
                className="rounded-lg border p-4 text-left hover:bg-muted"
              >
                <Baby className="mb-2 size-5 text-primary" />
                <b>Load CHDR demo records</b>
                <p className="text-xs text-muted-foreground">
                  Populate all child health workflows with fictional sample data
                </p>
              </button>
            )}
            <Link className="rounded-lg border p-4 hover:bg-muted" to="/midwife/children/register">
              <Baby className="mb-2 size-5 text-primary" />
              <b>Register a child</b>
              <p className="text-xs text-muted-foreground">Birth and household details</p>
            </Link>
            <Link className="rounded-lg border p-4 hover:bg-muted" to="/midwife/children">
              <Activity className="mb-2 size-5 text-primary" />
              <b>Open child registry</b>
              <p className="text-xs text-muted-foreground">Review longitudinal records</p>
            </Link>
            <Link className="rounded-lg border p-4 hover:bg-muted" to="/midwife/notifications">
              <ClipboardCheck className="mb-2 size-5 text-primary" />
              <b>Review follow-ups</b>
              <p className="text-xs text-muted-foreground">Due assessments and care tasks</p>
            </Link>
          </div>
          {seedError && (
            <p role="alert" className="mt-3 text-sm text-destructive">
              Could not save the demo records to browser storage.
            </p>
          )}
        </Panel>
        <Panel title="Priority notifications">
          <ul className="space-y-2">
            {notices.slice(0, 8).map((n) => (
              <li
                key={n.key}
                className="flex items-start justify-between gap-3 rounded-lg border p-3 text-sm"
              >
                <div>
                  <Link
                    to="/midwife/children/$id"
                    params={{ id: n.childId }}
                    className="font-semibold text-primary hover:underline"
                  >
                    {n.childName}
                  </Link>
                  <p className="text-muted-foreground">
                    {n.detail} · {n.date}
                  </p>
                </div>
                <StatusBadge status={n.severity} />
              </li>
            ))}
          </ul>
          {notices.length === 0 && (
            <p className="text-sm text-muted-foreground">No derived notifications.</p>
          )}
        </Panel>
      </div>
    </>
  );
}
