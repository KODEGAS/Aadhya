import { createFileRoute } from "@tanstack/react-router";
import { PageHeader, Panel, StatCard } from "@/components/layout/app-shell";
import { Baby, Activity, Syringe, ClipboardCheck } from "lucide-react";
import { useDB } from "@/lib/chdr/store";
import { deriveGrowth, growthConcern, vaccineRows, notifications } from "@/lib/chdr/rules";

export const Route = createFileRoute("/midwife/reports")({ component: Reports });
function Reports() {
  const db = useDB();
  const concerns = db.children.filter((c) => {
    const a = deriveGrowth(
      c,
      db.growth.filter((g) => g.childId === c.id),
    );
    return !!a.length && growthConcern(a[a.length - 1]!);
  }).length;
  const overdue = db.children.reduce(
    (n, c) => n + vaccineRows(c, db.vaccines).filter((v) => v.status === "OVERDUE").length,
    0,
  );
  const answered = db.assessments.filter((a) => a.status === "VERIFIED").length;
  return (
    <>
      <PageHeader
        title="Child health reports"
        subtitle="Calculated from locally stored preview records."
      />
      <div className="mb-6 grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <StatCard icon={Baby} label="Registered children" value={db.children.length} />
        <StatCard icon={Activity} label="Growth review flags" value={concerns} tone="warning" />
        <StatCard icon={Syringe} label="Overdue vaccines" value={overdue} tone="critical" />
        <StatCard icon={ClipboardCheck} label="Verified assessments" value={answered} />
      </div>
      <Panel title="Notification breakdown">
        <div className="grid gap-3 sm:grid-cols-2">
          {Object.entries(
            notifications(db).reduce<Record<string, number>>(
              (acc, n) => ({ ...acc, [n.type]: (acc[n.type] ?? 0) + 1 }),
              {},
            ),
          ).map(([k, v]) => (
            <div key={k} className="flex justify-between rounded-lg border p-3 text-sm">
              <span>{k.replaceAll("_", " ")}</span>
              <b>{v}</b>
            </div>
          ))}
        </div>
      </Panel>
    </>
  );
}
