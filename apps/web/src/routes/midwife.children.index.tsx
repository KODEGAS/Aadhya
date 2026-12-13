import { createFileRoute, Link } from "@tanstack/react-router";
import { useMemo, useState } from "react";
import { Search, Plus } from "lucide-react";
import { PageHeader, Panel, StatusBadge } from "@/components/layout/app-shell";
import { Input } from "@/components/ui/input";
import { useDB } from "@/lib/chdr/store";
import { exactAge } from "@/lib/chdr/rules";

export const Route = createFileRoute("/midwife/children/")({ component: ChildRegistry });

function ChildRegistry() {
  const db = useDB();
  const [q, setQ] = useState("");
  const rows = useMemo(
    () =>
      db.children.filter((c) =>
        [c.name, c.regNo, c.motherName, c.phmArea].some((v) =>
          v.toLowerCase().includes(q.toLowerCase()),
        ),
      ),
    [db.children, q],
  );
  return (
    <>
      <PageHeader
        title="Child health registry"
        subtitle={`${db.children.length} locally recorded child profiles`}
        actions={
          <Link
            to="/midwife/children/register"
            className="inline-flex items-center gap-2 rounded-lg bg-primary px-4 py-2 text-sm font-semibold text-primary-foreground"
          >
            <Plus className="size-4" /> Register child
          </Link>
        }
      />
      <div className="mb-4 rounded-lg border border-warning/30 bg-warning-soft p-3 text-sm text-warning">
        Preview storage only. Records are stored in this browser and are not synchronized to a
        secure clinical server. Do not enter identifiable patient data.
      </div>
      <Panel>
        <div className="relative mb-4">
          <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            value={q}
            onChange={(e) => setQ(e.target.value)}
            className="pl-9"
            placeholder="Search child, registration, mother or PHM area"
          />
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-sm">
            <thead className="text-left text-xs text-muted-foreground">
              <tr>
                <th className="pb-2">Child</th>
                <th>Registration</th>
                <th>Age</th>
                <th>Mother</th>
                <th>PHM area</th>
                <th>Records</th>
              </tr>
            </thead>
            <tbody className="divide-y">
              {rows.map((c) => (
                <tr key={c.id}>
                  <td className="py-3">
                    <Link
                      to="/midwife/children/$id"
                      params={{ id: c.id }}
                      className="font-semibold text-primary hover:underline"
                    >
                      {c.name}
                    </Link>
                    <div className="text-xs text-muted-foreground">
                      {c.sex} · {c.dob}
                    </div>
                  </td>
                  <td className="font-mono text-xs">{c.regNo}</td>
                  <td>
                    {(() => {
                      const a = exactAge(c.dob);
                      return `${a.years}y ${a.months}m ${a.days}d`;
                    })()}
                  </td>
                  <td>{c.motherName}</td>
                  <td>{c.phmArea}</td>
                  <td>
                    <StatusBadge status="ACTIVE" label="Open record" />
                  </td>
                </tr>
              ))}
              {rows.length === 0 && (
                <tr>
                  <td colSpan={6} className="py-10 text-center text-muted-foreground">
                    No matching children.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </Panel>
    </>
  );
}
