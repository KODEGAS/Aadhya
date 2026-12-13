import { createFileRoute } from "@tanstack/react-router";
import { format, parseISO } from "date-fns";
import { Pill } from "lucide-react";
import { PageHeader, StatusBadge } from "@/components/layout/app-shell";
import { medications } from "@/lib/demo/fixtures";

export const Route = createFileRoute("/portal/medications")({
  head: () => ({
    meta: [
      { title: "Medicines — Adhya" },
      {
        name: "description",
        content:
          "Supplements and medicines prescribed during your pregnancy, and what is ready to collect.",
      },
      { property: "og:title", content: "Medicines — Adhya" },
      { property: "og:description", content: "Your prescribed supplements and collection status." },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary" },
    ],
  }),
  component: () => (
    <>
      <PageHeader
        title="Medicines"
        subtitle="Prescribed by your care team. Do not stop any medicine without advice."
      />
      <div className="grid gap-4 sm:grid-cols-2">
        {medications
          .filter((m) => m.patientId === "m1")
          .map((m) => (
            <div key={m.id} className="surface flex gap-4 p-5">
              <span className="grid size-11 shrink-0 place-items-center rounded-lg bg-primary-soft text-primary-deep">
                <Pill className="size-5" />
              </span>
              <div className="flex-1">
                <div className="flex items-start justify-between gap-2">
                  <p className="font-semibold">
                    {m.name} <span className="font-normal text-muted-foreground">{m.dose}</span>
                  </p>
                  <StatusBadge
                    status={m.collected ? "COMPLETED" : "WARNING"}
                    label={m.collected ? "Collected" : "Ready to collect"}
                  />
                </div>
                <p className="text-sm text-muted-foreground">{m.frequency}</p>
                <p className="mt-2 text-xs text-muted-foreground">
                  Until {format(parseISO(m.end), "d MMM yyyy")}
                </p>
              </div>
            </div>
          ))}
      </div>
    </>
  ),
});
