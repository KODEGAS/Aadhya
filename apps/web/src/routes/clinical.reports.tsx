import { createFileRoute } from "@tanstack/react-router";
import { Activity, CalendarCheck, HeartPulse, Users } from "lucide-react";
import { PageHeader, Panel, StatCard } from "@/components/layout/app-shell";
import { Button } from "@/components/ui/button";
import {
  attendanceRate,
  clinics,
  clinicSummary,
  deliveries,
  pregnancies,
  registrationsByMonth,
  riskBreakdown,
} from "@/lib/demo/fixtures";

export const Route = createFileRoute("/clinical/reports")({
  head: () => ({
    meta: [
      { title: "Reports — Adhya" },
      {
        name: "description",
        content: "Caseload, risk, attendance and clinic reports for maternal care.",
      },
      { property: "og:title", content: "Reports — Adhya" },
      { property: "og:description", content: "Maternal care reports and summaries." },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary" },
    ],
  }),
  component: Reports,
});

function downloadCsv() {
  const rows = [
    ["Clinic", "Mothers", "High risk", "Upcoming", "Missed"],
    ...clinics.map((c) => {
      const s = clinicSummary(c.name);
      return [c.name, s.mothers, s.highRisk, s.upcoming, s.missed];
    }),
  ];
  const blob = new Blob([rows.map((r) => r.join(",")).join("\n")], { type: "text/csv" });
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = "adhya-clinic-report-demo.csv";
  a.click();
}

function Reports() {
  const risk = riskBreakdown();
  const total = risk.reduce((n, r) => n + r.count, 0) || 1;
  const maxReg = Math.max(...registrationsByMonth.map((r) => r.count), 1);
  return (
    <>
      <PageHeader
        title="Reports"
        subtitle="Figures are calculated from demo data only."
        actions={
          <Button variant="outline" onClick={downloadCsv}>
            Download clinic CSV
          </Button>
        }
      />
      <div className="mb-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard
          label="Active pregnancies"
          value={pregnancies.filter((p) => p.status === "ACTIVE").length}
          icon={Users}
        />
        <StatCard
          label="High risk"
          value={risk.find((r) => r.risk === "HIGH")?.count ?? 0}
          icon={HeartPulse}
          tone="critical"
        />
        <StatCard
          label="Visit attendance"
          value={`${attendanceRate()}%`}
          hint="Completed vs missed"
          icon={CalendarCheck}
        />
        <StatCard label="Deliveries recorded" value={deliveries.length} icon={Activity} />
      </div>
      <div className="grid gap-4 lg:grid-cols-2">
        <Panel title="Risk distribution">
          <div className="space-y-3">
            {risk.map((r) => (
              <div key={r.risk}>
                <div className="flex justify-between text-sm">
                  <span>{r.risk.charAt(0) + r.risk.slice(1).toLowerCase()}</span>
                  <span className="font-semibold">{r.count}</span>
                </div>
                <div className="mt-1 h-2 rounded-full bg-muted">
                  <div
                    className="h-2 rounded-full bg-primary"
                    style={{ width: `${(r.count / total) * 100}%` }}
                  />
                </div>
              </div>
            ))}
          </div>
        </Panel>
        <Panel title="Registrations by month">
          <div className="space-y-2">
            {registrationsByMonth.map((r) => {
              const label = r.month;
              const val = r.count;
              return (
                <div key={label} className="flex items-center gap-3 text-sm">
                  <span className="w-12 text-muted-foreground">{label}</span>
                  <div className="h-2 flex-1 rounded-full bg-muted">
                    <div
                      className="h-2 rounded-full bg-primary"
                      style={{ width: `${(val / maxReg) * 100}%` }}
                    />
                  </div>
                  <span className="w-8 text-right font-semibold">{val}</span>
                </div>
              );
            })}
          </div>
        </Panel>
        <Panel title="By clinic" className="lg:col-span-2">
          <table className="w-full text-sm">
            <thead className="text-left text-muted-foreground">
              <tr>
                <th className="py-2">Clinic</th>
                <th>Mothers</th>
                <th>High risk</th>
                <th>Upcoming</th>
                <th>Missed</th>
              </tr>
            </thead>
            <tbody>
              {clinics.map((c) => {
                const s = clinicSummary(c.name);
                return (
                  <tr key={c.id} className="border-t border-border">
                    <td className="py-2 font-medium">{c.name}</td>
                    <td>{s.mothers}</td>
                    <td>{s.highRisk}</td>
                    <td>{s.upcoming}</td>
                    <td>{s.missed}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </Panel>
      </div>
    </>
  );
}
