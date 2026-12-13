import { createFileRoute } from "@tanstack/react-router";
import { PageHeader, Panel, StatusBadge } from "@/components/layout/app-shell";
import { auditLog } from "@/lib/demo/fixtures";

export const Route = createFileRoute("/admin/audit-logs")({
  head: () => ({
    meta: [
      { title: "Audit log — Adhya" },
      {
        name: "description",
        content: "Every read, write, export and sign-in across the platform.",
      },
      { property: "og:title", content: "Audit log — Adhya" },
      { property: "og:description", content: "Platform-wide access audit trail." },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary" },
    ],
  }),
  component: () => (
    <>
      <PageHeader title="Audit log" subtitle="Read-only. Entries cannot be edited or deleted." />
      <Panel>
        <div className="overflow-x-auto">
          <table className="w-full text-sm">
            <thead className="text-left text-xs text-muted-foreground">
              <tr>
                <th className="pb-2">Time</th>
                <th className="pb-2">Actor</th>
                <th className="pb-2">Action</th>
                <th className="pb-2">Resource</th>
                <th className="pb-2">Outcome</th>
              </tr>
            </thead>
            <tbody className="divide-y">
              {auditLog.map((l) => (
                <tr key={l.id}>
                  <td className="py-3 font-mono text-xs">{l.at}</td>
                  <td>
                    <span className="font-semibold">{l.actor}</span>{" "}
                    <span className="text-xs text-muted-foreground">{l.role}</span>
                  </td>
                  <td className="font-mono text-xs">{l.action}</td>
                  <td className="font-mono text-xs">{l.resource}</td>
                  <td>
                    <StatusBadge status={l.outcome} />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Panel>
    </>
  ),
});
