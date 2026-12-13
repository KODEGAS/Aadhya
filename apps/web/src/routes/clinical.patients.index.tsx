import { createFileRoute, Link } from "@tanstack/react-router";
import { useMemo, useState } from "react";
import { Search } from "lucide-react";
import { PageHeader, Panel, StatusBadge } from "@/components/layout/app-shell";
import { Input } from "@/components/ui/input";
import { ageYears, gestationalAge, mothers, pregnancyFor } from "@/lib/demo/fixtures";

export const Route = createFileRoute("/clinical/patients/")({
  head: () => ({
    meta: [
      { title: "Patient registry — Adhya" },
      {
        name: "description",
        content: "Search mothers by name or OPD number and filter by risk level.",
      },
      { property: "og:title", content: "Patient registry — Adhya" },
      { property: "og:description", content: "Search and filter registered mothers." },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary" },
    ],
  }),
  component: Registry,
});

const riskFilters = ["ALL", "HIGH", "MODERATE", "LOW"] as const;

function Registry() {
  const [q, setQ] = useState("");
  const [risk, setRisk] = useState<(typeof riskFilters)[number]>("ALL");
  const rows = useMemo(
    () =>
      mothers.filter(
        (m) =>
          (risk === "ALL" || m.risk === risk) &&
          (m.name.toLowerCase().includes(q.toLowerCase()) ||
            m.opd.toLowerCase().includes(q.toLowerCase())),
      ),
    [q, risk],
  );

  return (
    <>
      <PageHeader
        title="Patient registry"
        subtitle={`${mothers.length} mothers in your authorised caseload`}
      />
      <Panel>
        <div className="mb-4 flex flex-wrap items-center gap-3">
          <div className="relative min-w-60 flex-1">
            <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
            <Input
              value={q}
              onChange={(e) => setQ(e.target.value)}
              placeholder="Search name or OPD number"
              className="pl-9"
              aria-label="Search patients"
            />
          </div>
          <div className="flex gap-1 rounded-lg bg-muted p-1">
            {riskFilters.map((r) => (
              <button
                key={r}
                onClick={() => setRisk(r)}
                className={`rounded-md px-3 py-1.5 text-xs font-semibold ${risk === r ? "bg-card shadow-sm" : "text-muted-foreground"}`}
              >
                {r === "ALL" ? "All" : r.charAt(0) + r.slice(1).toLowerCase()}
              </button>
            ))}
          </div>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-sm">
            <thead className="text-left text-xs text-muted-foreground">
              <tr>
                <th className="pb-2">Patient</th>
                <th className="pb-2">OPD</th>
                <th className="pb-2">Age</th>
                <th className="pb-2">Gestation</th>
                <th className="pb-2">Midwife</th>
                <th className="pb-2">Risk</th>
              </tr>
            </thead>
            <tbody className="divide-y">
              {rows.map((m) => {
                const p = pregnancyFor(m.id);
                const ga = p && gestationalAge(p.lmp);
                return (
                  <tr key={m.id} className="hover:bg-muted/50">
                    <td className="py-3">
                      <Link
                        to="/clinical/patients/$id"
                        params={{ id: m.id }}
                        className="font-semibold text-primary hover:underline"
                      >
                        {m.name}
                      </Link>
                      <div className="text-xs text-muted-foreground">{m.district}</div>
                    </td>
                    <td className="font-mono text-xs">{m.opd}</td>
                    <td>{ageYears(m.dob)}</td>
                    <td>{ga ? `${ga.weeks}w ${ga.days}d` : "—"}</td>
                    <td className="text-muted-foreground">{m.midwife}</td>
                    <td>
                      <StatusBadge status={m.risk} />
                    </td>
                  </tr>
                );
              })}
              {rows.length === 0 && (
                <tr>
                  <td colSpan={6} className="py-10 text-center text-muted-foreground">
                    No patients match your search.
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
