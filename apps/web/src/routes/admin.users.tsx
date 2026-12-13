import { createFileRoute } from "@tanstack/react-router";
import { PageHeader, Panel, StatusBadge } from "@/components/layout/app-shell";
import { users } from "@/lib/demo/fixtures";

export const Route = createFileRoute("/admin/users")({
  head: () => ({
    meta: [
      { title: "Users & roles — Adhya" },
      { name: "description", content: "Manage patient, clinician and administrator accounts." },
      { property: "og:title", content: "Users & roles — Adhya" },
      { property: "og:description", content: "Account and role management." },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary" },
    ],
  }),
  component: () => (
    <>
      <PageHeader
        title="Users & roles"
        subtitle="Roles: Patient, Doctor, Nurse, Midwife, Admin, System"
      />
      <Panel>
        <div className="overflow-x-auto">
          <table className="w-full text-sm">
            <thead className="text-left text-xs text-muted-foreground">
              <tr>
                <th className="pb-2">Name</th>
                <th className="pb-2">Role</th>
                <th className="pb-2">Clinic</th>
                <th className="pb-2">Last sign-in</th>
                <th className="pb-2">Status</th>
              </tr>
            </thead>
            <tbody className="divide-y">
              {users.map((u) => (
                <tr key={u.id}>
                  <td className="py-3">
                    <div className="font-semibold">{u.name}</div>
                    <div className="text-xs text-muted-foreground">{u.email}</div>
                  </td>
                  <td>
                    <span className="rounded-md bg-primary-soft px-2 py-0.5 font-mono text-xs text-primary-deep">
                      {u.role}
                    </span>
                  </td>
                  <td className="text-muted-foreground">{u.clinic}</td>
                  <td className="text-muted-foreground">{u.lastLogin}</td>
                  <td>
                    <StatusBadge status={u.status} />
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
