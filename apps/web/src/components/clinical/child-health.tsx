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
import { Panel, StatusBadge } from "@/components/layout/app-shell";
import { ageLabel, growth, vaccinationStatus, vaccinations, type Child } from "@/lib/demo/fixtures";

export function ChildHealth({ child }: { child: Child }) {
  const vax = vaccinations.filter((v) => v.childId === child.id);
  const pts = growth.filter((g) => g.childId === child.id);
  const latest = pts[pts.length - 1] ?? { weightKg: child.birthWeightKg, heightCm: 0 };
  return (
    <div className="space-y-6">
      <div className="grid gap-4 sm:grid-cols-4">
        {[
          ["Age", ageLabel(child.dob)],
          ["Birth weight", `${child.birthWeightKg} kg`],
          ["Latest weight", `${latest.weightKg} kg`],
          ["Latest height", `${latest.heightCm} cm`],
        ].map(([k, v]) => (
          <div key={k} className="surface p-4">
            <p className="text-xs text-muted-foreground">{k}</p>
            <p className="font-display text-xl font-semibold">{v}</p>
          </div>
        ))}
      </div>
      <div className="grid gap-6 lg:grid-cols-2">
        <Panel title="Growth — weight for age (kg)">
          <div className="h-64">
            <ResponsiveContainer>
              <LineChart data={pts}>
                <CartesianGrid stroke="var(--border)" vertical={false} />
                <XAxis
                  dataKey="ageMonths"
                  tickFormatter={(m) => `${m}m`}
                  stroke="var(--muted-foreground)"
                  fontSize={12}
                />
                <YAxis stroke="var(--muted-foreground)" fontSize={12} />
                <Tooltip />
                <Line
                  type="monotone"
                  dataKey="weightKg"
                  name="Weight"
                  stroke="var(--primary)"
                  strokeWidth={2.5}
                  dot={{ r: 3 }}
                />
              </LineChart>
            </ResponsiveContainer>
          </div>
          <p className="mt-2 text-xs text-muted-foreground">
            WHO reference bands will appear once growth standards are integrated.
          </p>
        </Panel>
        <Panel title="Vaccination schedule">
          <ul className="divide-y">
            {vax.map((v) => {
              const s = vaccinationStatus(v);
              return (
                <li key={v.id} className="flex items-center justify-between gap-3 py-2.5 text-sm">
                  <div>
                    <p className="font-semibold">
                      {v.vaccine}{" "}
                      <span className="font-normal text-muted-foreground">· {v.dose}</span>
                    </p>
                    <p className="text-xs text-muted-foreground">
                      {v.givenDate
                        ? `Given ${format(parseISO(v.givenDate), "d MMM yyyy")}`
                        : `Due ${format(parseISO(v.dueDate), "d MMM yyyy")}`}
                    </p>
                  </div>
                  <StatusBadge status={s} />
                </li>
              );
            })}
          </ul>
        </Panel>
      </div>
    </div>
  );
}
