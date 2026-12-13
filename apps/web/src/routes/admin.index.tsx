import { createFileRoute, Link } from "@tanstack/react-router";
import { Activity, Building2, ShieldAlert, Users } from "lucide-react";
import { PageHeader, Panel, StatCard, StatusBadge } from "@/components/layout/app-shell";
import { auditLog, users } from "@/lib/demo/fixtures";

export const Route = createFileRoute("/admin/")({
  head: () => ({
    meta: [
      { title: "Administration — Adhya" },
      { name: "description", content: "Platform health, user accounts and security events." },
      { property: "og:title", content: "Administration — Adhya" },
      { property: "og:description", content: "Users, clinics and security overview." },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary" },
    ],
  }),
  component: () => {
    const denied = auditLog.filter((l) => l.outcome === "DENIED");
    const clinics = new Set(users.map((u) => u.clinic).filter((c) => c.includes("Clinic"))).size;
    return (
      <>
        <PageHeader title="Administration" subtitle="Platform overview" />
        <div className="mb-6 grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
          <StatCard
            icon={Users}
            label="User accounts"
            value={users.length}
            hint={`${users.filter((u) => u.status === "SUSPENDED").length} suspended`}
          />
          <StatCard icon={Building2} label="Clinics" value={clinics} tone="info" />
          <StatCard
            icon={ShieldAlert}
            label="Denied access (24h)"
            value={denied.length}
            tone="critical"
          />
          <StatCard
            icon={Activity}
            label="API status"
            value="Not connected"
            hint="Demo fixtures in use"
            tone="warning"
          />
        </div>
        <Panel
          title="Recent security events"
          action={
            <Link to="/admin/audit-logs" className="text-sm font-semibold text-primary">
              Full log
            </Link>
          }
        >
          <ul className="divide-y">
            {denied.map((l) => (
              <li
                key={l.id}
                className="flex flex-wrap items-center justify-between gap-2 py-3 text-sm"
              >
                <span>
                  <span className="font-semibold">{l.actor}</span> ({l.role}) attempted{" "}
                  <span className="font-mono">{l.action}</span> on{" "}
                  <span className="font-mono">{l.resource}</span>
                </span>
                <span className="flex items-center gap-3 text-muted-foreground">
                  {l.at}
                  <StatusBadge status={l.outcome} />
                </span>
              </li>
            ))}
          </ul>
        </Panel>
      </>
    );
  },
});
