import { createFileRoute } from "@tanstack/react-router";
import { format, parseISO } from "date-fns";
import { PageHeader, Panel, StatusBadge } from "@/components/layout/app-shell";
import { appointments } from "@/lib/demo/fixtures";

export const Route = createFileRoute("/portal/appointments")({
  head: () => ({
    meta: [
      { title: "Appointments — Adhya" },
      { name: "description", content: "Your upcoming and past clinic visits and scans." },
      { property: "og:title", content: "Appointments — Adhya" },
      { property: "og:description", content: "Upcoming and past clinic visits." },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary" },
    ],
  }),
  component: () => {
    const mine = appointments
      .filter((a) => a.patientId === "m1")
      .sort((a, b) => b.date.localeCompare(a.date));
    return (
      <>
        <PageHeader
          title="Appointments"
          subtitle="Bring your pregnancy record book to every visit."
        />
        <Panel>
          <ul className="divide-y">
            {mine.map((a) => (
              <li key={a.id} className="flex flex-wrap items-center gap-4 py-4">
                <div className="w-28 text-sm font-semibold">
                  {format(parseISO(a.date), "EEE d MMM")}
                  <div className="text-xs font-normal text-muted-foreground">{a.time}</div>
                </div>
                <div className="min-w-0 flex-1">
                  <p className="font-semibold">{a.type}</p>
                  <p className="text-sm text-muted-foreground">
                    {a.clinic} · {a.provider}
                  </p>
                </div>
                <StatusBadge status={a.status} />
              </li>
            ))}
          </ul>
        </Panel>
      </>
    );
  },
});
