import { createFileRoute, Link } from "@tanstack/react-router";
import { format, parseISO } from "date-fns";
import { Baby, Calendar, Pill, Sprout } from "lucide-react";
import { PageHeader, Panel, StatCard, StatusBadge } from "@/components/layout/app-shell";
import { Progress } from "@/components/ui/progress";
import { isLinkedToDemoMother, useDB } from "@/lib/chdr/store";
import {
  alerts,
  appointments,
  children,
  eddFromLmp,
  gestationalAge,
  medications,
  pregnancyFor,
  trimester,
  vaccinationStatus,
  vaccinations,
  ageLabel,
} from "@/lib/demo/fixtures";

export const Route = createFileRoute("/portal/")({
  head: () => ({
    meta: [
      { title: "My dashboard — Adhya" },
      {
        name: "description",
        content:
          "Your pregnancy progress, next visit, medicines and children's health at a glance.",
      },
      { property: "og:title", content: "My dashboard — Adhya" },
      {
        property: "og:description",
        content: "Pregnancy progress, appointments and child health at a glance.",
      },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary" },
    ],
  }),
  component: MotherHome,
});

function MotherHome() {
  const linkedChdrChildren = useDB().children.filter(isLinkedToDemoMother);
  const preg = pregnancyFor("m1")!;
  const ga = gestationalAge(preg.lmp);
  const edd = eddFromLmp(preg.lmp);
  const next = appointments.filter((a) => a.patientId === "m1" && a.status === "SCHEDULED")[0]!;
  const meds = medications.filter((m) => m.patientId === "m1");
  const child = children[0]!;
  const nextVax = vaccinations.find(
    (v) => v.childId === child.id && vaccinationStatus(v) !== "GIVEN",
  );
  const myAlerts = alerts.filter((a) => a.patientId === "m1");

  return (
    <>
      <PageHeader
        title="Good evening, Kamala"
        subtitle={`Wednesday, 4 November 2026 · ${preg.status === "ACTIVE" ? "Pregnancy active" : ""}`}
      />

      <section className="surface mb-6 overflow-hidden">
        <div className="grid gap-6 bg-primary-soft p-6 md:grid-cols-[1fr_auto]">
          <div>
            <p className="text-sm font-semibold text-primary-deep">
              Trimester {trimester(ga.weeks)}
            </p>
            <p className="mt-1 font-display text-4xl font-semibold text-primary-deep">
              {ga.weeks} weeks {ga.days} days
            </p>
            <p className="mt-2 text-sm text-primary-deep/80">
              Estimated due date {format(edd, "d MMMM yyyy")}
            </p>
            <Progress value={(ga.totalDays / 280) * 100} className="mt-5 h-2.5 max-w-lg" />
          </div>
          <Link
            to="/portal/pregnancy"
            className="self-end text-sm font-semibold text-primary-deep underline-offset-4 hover:underline"
          >
            See pregnancy timeline →
          </Link>
        </div>
      </section>

      <div className="mb-6 grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <StatCard
          icon={Calendar}
          label="Next visit"
          value={format(parseISO(next.date), "d MMM")}
          hint={`${next.time} · ${next.type}`}
        />
        <StatCard
          icon={Pill}
          label="Active medicines"
          value={meds.length}
          hint={`${meds.filter((m) => !m.collected).length} to collect`}
          tone="info"
        />
        <StatCard
          icon={Sprout}
          label="Risk level"
          value={<StatusBadge status={preg.risk} />}
          hint={preg.riskFactors.join(", ") || "No risk factors"}
          tone="warning"
        />
        <StatCard
          icon={Baby}
          label={child.name}
          value={ageLabel(child.dob)}
          hint={nextVax ? `Next: ${nextVax.vaccine}` : "Vaccines up to date"}
          tone="success"
        />
      </div>

      {linkedChdrChildren.length > 0 && (
        <Panel
          title="My child's health record"
          action={<span className="text-xs text-muted-foreground">Shared by your PHM</span>}
        >
          <ul className="divide-y">
            {linkedChdrChildren.map((c) => (
              <li key={c.id} className="flex items-center justify-between gap-3 py-3">
                <div>
                  <p className="font-semibold">{c.name}</p>
                  <p className="text-xs text-muted-foreground">
                    CHDR {c.regNo} · Born {format(parseISO(c.dob), "d MMM yyyy")}
                  </p>
                </div>
                <Link
                  to="/portal/children/$id"
                  params={{ id: c.id }}
                  className="text-sm font-semibold text-primary hover:underline"
                >
                  View health record →
                </Link>
              </li>
            ))}
          </ul>
        </Panel>
      )}

      <div className="grid gap-6 lg:grid-cols-2">
        <Panel title="Reminders">
          <ul className="space-y-3">
            {myAlerts.map((a) => (
              <li key={a.id} className="flex items-start gap-3 rounded-lg bg-info-soft p-3">
                <StatusBadge status={a.severity} />
                <div>
                  <p className="text-sm font-semibold">{a.title}</p>
                  <p className="text-sm text-muted-foreground">{a.detail}</p>
                </div>
              </li>
            ))}
          </ul>
        </Panel>
        <Panel
          title="Upcoming appointments"
          action={
            <Link to="/portal/appointments" className="text-sm font-semibold text-primary">
              View all
            </Link>
          }
        >
          <ul className="divide-y">
            {appointments
              .filter((a) => a.patientId === "m1" && a.status === "SCHEDULED")
              .map((a) => (
                <li key={a.id} className="flex items-center gap-4 py-3">
                  <div className="w-14 rounded-lg bg-primary-soft py-1.5 text-center text-primary-deep">
                    <div className="text-xs font-semibold uppercase">
                      {format(parseISO(a.date), "MMM")}
                    </div>
                    <div className="font-display text-lg font-semibold leading-none">
                      {format(parseISO(a.date), "d")}
                    </div>
                  </div>
                  <div>
                    <p className="text-sm font-semibold">{a.type}</p>
                    <p className="text-xs text-muted-foreground">
                      {a.time} · {a.clinic} · {a.provider}
                    </p>
                  </div>
                </li>
              ))}
          </ul>
        </Panel>
      </div>
    </>
  );
}
