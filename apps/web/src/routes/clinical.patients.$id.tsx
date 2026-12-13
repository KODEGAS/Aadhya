import { createFileRoute, Link, notFound } from "@tanstack/react-router";
import { format, parseISO } from "date-fns";
import { PageHeader, Panel, StatusBadge } from "@/components/layout/app-shell";
import { ChildHealth } from "@/components/clinical/child-health";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import {
  ageYears,
  appointments,
  children,
  eddFromLmp,
  gestationalAge,
  getMother,
  medications,
  observations,
  pregnancyFor,
  trimester,
} from "@/lib/demo/fixtures";

export const Route = createFileRoute("/clinical/patients/$id")({
  loader: ({ params }) => {
    const mother = getMother(params.id);
    if (!mother) throw notFound();
    return { mother };
  },
  head: ({ loaderData }) => ({
    meta: [
      { title: `${loaderData?.mother.name ?? "Patient"} — Clinical record — Adhya` },
      {
        name: "description",
        content: "Longitudinal maternal record: pregnancy, observations, medicines and children.",
      },
      { property: "og:title", content: "Clinical patient record — Adhya" },
      { property: "og:description", content: "Longitudinal maternal and child record." },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary" },
    ],
  }),
  component: PatientProfile,
});

function PatientProfile() {
  const { mother: m } = Route.useLoaderData();
  const preg = pregnancyFor(m.id);
  const ga = preg && gestationalAge(preg.lmp);
  const obs = preg ? observations.filter((o) => o.pregnancyId === preg.id) : [];
  const kids = children.filter((c) => c.motherId === m.id);

  return (
    <>
      <PageHeader
        title={m.name}
        subtitle={`${m.opd} · ${ageYears(m.dob)} years · Blood group ${m.bloodGroup} · ${m.district}`}
        actions={
          <div className="flex items-center gap-3">
            {preg && (
              <Link
                to="/clinical/pregnancies/$id/ultrasound"
                params={{ id: preg.id }}
                className="text-sm font-semibold text-primary hover:underline"
              >
                Scans, delivery &amp; postnatal →
              </Link>
            )}
            <StatusBadge
              status={m.risk}
              label={`${m.risk.charAt(0) + m.risk.slice(1).toLowerCase()} risk`}
            />
          </div>
        }
      />
      {preg && ga && (
        <div className="mb-6 grid gap-4 sm:grid-cols-4">
          {[
            ["Gestation", `${ga.weeks}w ${ga.days}d · T${trimester(ga.weeks)}`],
            ["EDD", format(eddFromLmp(preg.lmp), "d MMM yyyy")],
            ["Obstetric", `G${preg.gravida} P${preg.para}`],
            ["Risk factors", preg.riskFactors.join(", ") || "None"],
          ].map(([k, v]) => (
            <div key={k} className="surface p-4">
              <p className="text-xs text-muted-foreground">{k}</p>
              <p className="font-semibold">{v}</p>
            </div>
          ))}
        </div>
      )}
      <Tabs defaultValue="obs">
        <TabsList>
          <TabsTrigger value="obs">Observations</TabsTrigger>
          <TabsTrigger value="visits">Visits</TabsTrigger>
          <TabsTrigger value="meds">Medicines</TabsTrigger>
          <TabsTrigger value="children">Children ({kids.length})</TabsTrigger>
        </TabsList>
        <TabsContent value="obs" className="mt-4">
          <Panel>
            <table className="w-full text-sm">
              <thead className="text-left text-xs text-muted-foreground">
                <tr>
                  <th className="pb-2">Date</th>
                  <th className="pb-2">Observation</th>
                  <th className="pb-2">Value</th>
                  <th className="pb-2">LOINC</th>
                  <th className="pb-2">By</th>
                  <th />
                </tr>
              </thead>
              <tbody className="divide-y">
                {obs.map((o) => (
                  <tr key={o.id}>
                    <td className="py-2.5">{format(parseISO(o.date), "d MMM yyyy")}</td>
                    <td>{o.type}</td>
                    <td className="font-semibold">
                      {o.value} {o.unit}
                    </td>
                    <td className="font-mono text-xs text-muted-foreground">{o.loinc}</td>
                    <td className="text-muted-foreground">{o.recordedBy}</td>
                    <td>
                      {o.flag && (
                        <StatusBadge
                          status={o.flag === "HIGH" ? "CRITICAL" : "WARNING"}
                          label={o.flag}
                        />
                      )}
                    </td>
                  </tr>
                ))}
                {obs.length === 0 && (
                  <tr>
                    <td colSpan={6} className="py-8 text-center text-muted-foreground">
                      No observations recorded.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </Panel>
        </TabsContent>
        <TabsContent value="visits" className="mt-4">
          <Panel>
            <ul className="divide-y">
              {appointments
                .filter((a) => a.patientId === m.id)
                .map((a) => (
                  <li key={a.id} className="flex items-center justify-between py-3 text-sm">
                    <span>
                      <span className="font-semibold">
                        {format(parseISO(a.date), "d MMM yyyy")} {a.time}
                      </span>{" "}
                      · {a.type}
                    </span>
                    <StatusBadge status={a.status} />
                  </li>
                ))}
            </ul>
          </Panel>
        </TabsContent>
        <TabsContent value="meds" className="mt-4">
          <Panel>
            <ul className="divide-y">
              {medications
                .filter((x) => x.patientId === m.id)
                .map((x) => (
                  <li key={x.id} className="flex justify-between py-3 text-sm">
                    <span>
                      <span className="font-semibold">{x.name}</span> {x.dose} · {x.frequency}
                    </span>
                    <span className="text-muted-foreground">
                      {x.collected ? "Collected" : "Not collected"}
                    </span>
                  </li>
                ))}
              {medications.every((x) => x.patientId !== m.id) && (
                <li className="py-8 text-center text-sm text-muted-foreground">
                  No medicines prescribed.
                </li>
              )}
            </ul>
          </Panel>
        </TabsContent>
        <TabsContent value="children" className="mt-4 space-y-6">
          {kids.length === 0 && (
            <Panel>
              <p className="py-6 text-center text-sm text-muted-foreground">
                No children linked to this mother.
              </p>
            </Panel>
          )}
          {kids.map((c) => (
            <div key={c.id}>
              <h3 className="mb-3 font-semibold">{c.name}</h3>
              <ChildHealth child={c} />
            </div>
          ))}
        </TabsContent>
      </Tabs>
    </>
  );
}
