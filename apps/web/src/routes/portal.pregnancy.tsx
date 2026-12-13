import { createFileRoute } from "@tanstack/react-router";
import { format, parseISO } from "date-fns";
import {
  CartesianGrid,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { Check } from "lucide-react";
import { PageHeader, Panel, StatusBadge } from "@/components/layout/app-shell";
import {
  eddFromLmp,
  gestationalAge,
  observations,
  pregnancyFor,
  weightTrend,
} from "@/lib/demo/fixtures";
import { cn } from "@/lib/utils";

export const Route = createFileRoute("/portal/pregnancy")({
  head: () => ({
    meta: [
      { title: "My pregnancy — Adhya" },
      {
        name: "description",
        content:
          "Week-by-week milestones, weight trend and clinical measurements shared by your care team.",
      },
      { property: "og:title", content: "My pregnancy — Adhya" },
      { property: "og:description", content: "Milestones, weight trend and shared measurements." },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary" },
    ],
  }),
  component: MyPregnancy,
});

const milestones = [
  { week: 8, title: "Booking visit", desc: "Registration, blood group, baseline tests" },
  { week: 12, title: "Dating scan", desc: "Confirms due date and number of babies" },
  { week: 20, title: "Anomaly scan", desc: "Detailed check of baby's development" },
  { week: 26, title: "Glucose screening", desc: "Checks for gestational diabetes" },
  { week: 28, title: "Third trimester begins", desc: "Visits every 2 weeks from now" },
  { week: 36, title: "Birth plan review", desc: "Discuss delivery hospital and signs of labour" },
  { week: 40, title: "Due date", desc: "Most babies arrive between 37 and 42 weeks" },
];

function MyPregnancy() {
  const preg = pregnancyFor("m1")!;
  const ga = gestationalAge(preg.lmp);
  const obs = observations.filter((o) => o.pregnancyId === preg.id);

  return (
    <>
      <PageHeader
        title="My pregnancy"
        subtitle={`LMP ${format(parseISO(preg.lmp), "d MMM yyyy")} · Due ${format(eddFromLmp(preg.lmp), "d MMM yyyy")} · G${preg.gravida} P${preg.para}`}
      />
      <div className="grid gap-6 lg:grid-cols-[1fr_1.3fr]">
        <Panel title="Timeline">
          <ol className="relative ml-3 border-l-2 border-border">
            {milestones.map((m) => {
              const done = ga.weeks >= m.week;
              const current = !done && milestones.find((x) => ga.weeks < x.week) === m;
              return (
                <li key={m.week} className="mb-6 ml-6 last:mb-0">
                  <span
                    className={cn(
                      "absolute -left-[11px] grid size-5 place-items-center rounded-full border-2",
                      done
                        ? "border-primary bg-primary text-primary-foreground"
                        : current
                          ? "border-primary bg-card"
                          : "border-border bg-card",
                    )}
                  >
                    {done && <Check className="size-3" />}
                  </span>
                  <p className="text-xs font-semibold text-muted-foreground">Week {m.week}</p>
                  <p className={cn("font-semibold", current && "text-primary")}>
                    {m.title}
                    {current && " · next"}
                  </p>
                  <p className="text-sm text-muted-foreground">{m.desc}</p>
                </li>
              );
            })}
          </ol>
        </Panel>
        <div className="space-y-6">
          <Panel title="Weight trend (kg)">
            <div className="h-56">
              <ResponsiveContainer>
                <LineChart data={weightTrend}>
                  <CartesianGrid stroke="var(--border)" vertical={false} />
                  <XAxis
                    dataKey="week"
                    tickFormatter={(w) => `${w}w`}
                    stroke="var(--muted-foreground)"
                    fontSize={12}
                  />
                  <YAxis
                    domain={["dataMin - 2", "dataMax + 2"]}
                    stroke="var(--muted-foreground)"
                    fontSize={12}
                  />
                  <Tooltip />
                  <Line
                    type="monotone"
                    dataKey="weight"
                    stroke="var(--primary)"
                    strokeWidth={2.5}
                    dot={{ r: 3 }}
                  />
                </LineChart>
              </ResponsiveContainer>
            </div>
          </Panel>
          <Panel title="Measurements shared with you">
            <div className="overflow-x-auto">
              <table className="w-full text-sm">
                <thead className="text-left text-xs text-muted-foreground">
                  <tr>
                    <th className="pb-2">Date</th>
                    <th className="pb-2">Measurement</th>
                    <th className="pb-2">Result</th>
                    <th className="pb-2" />
                  </tr>
                </thead>
                <tbody className="divide-y">
                  {obs.map((o) => (
                    <tr key={o.id}>
                      <td className="py-2.5">{format(parseISO(o.date), "d MMM")}</td>
                      <td>{o.type}</td>
                      <td className="font-semibold">
                        {o.value}{" "}
                        <span className="font-normal text-muted-foreground">{o.unit}</span>
                      </td>
                      <td>
                        {o.flag && (
                          <StatusBadge
                            status={o.flag === "LOW" ? "WARNING" : "CRITICAL"}
                            label={o.flag === "LOW" ? "Low" : "High"}
                          />
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </Panel>
        </div>
      </div>
    </>
  );
}
