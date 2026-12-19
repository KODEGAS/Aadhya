import { useEffect, useState } from "react";
import { createFileRoute, Link } from "@tanstack/react-router";
import { format, parseISO } from "date-fns";
import { Check } from "lucide-react";
import { Panel, StatusBadge } from "@/components/layout/app-shell";
import { api, useWorkspace, WorkspaceApiError } from "@/ui/workspace";
import { ClinicalAction } from "@/ui/clinical-actions";
import { epdsLevel, type PostpartumVisit } from "@/lib/demo/fixtures";
import { postnatalContacts } from "@/lib/postpartum-care";
import { cn } from "@/lib/utils";

export const Route = createFileRoute("/clinical/pregnancies/$id/postpartum")({
  head: () => ({
    meta: [
      { title: "Postpartum care — Adhya" },
      {
        name: "description",
        content: "Postnatal visits, recovery checks, breastfeeding and maternal mood screening.",
      },
      { property: "og:title", content: "Postpartum care — Adhya" },
      { property: "og:description", content: "Postnatal follow-up for mother after birth." },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary" },
    ],
  }),
  component: PostpartumPage,
});

function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function unwrapRecord(value: unknown): unknown {
  return isObject(value) && "data" in value ? value["data"] : value;
}

function isPostpartumVisit(value: unknown): value is PostpartumVisit {
  if (!isObject(value)) return false;
  const feeding = value["breastfeeding"];
  return (
    typeof value["id"] === "string" &&
    typeof value["pregnancyId"] === "string" &&
    typeof value["date"] === "string" &&
    typeof value["dayAfterBirth"] === "number" &&
    typeof value["bp"] === "string" &&
    typeof value["temperatureC"] === "number" &&
    typeof value["uterus"] === "string" &&
    typeof value["lochia"] === "string" &&
    (feeding === "Exclusive" || feeding === "Mixed" || feeding === "Not breastfeeding") &&
    typeof value["epds"] === "number" &&
    typeof value["provider"] === "string" &&
    (value["contraception"] === undefined || typeof value["contraception"] === "string")
  );
}

function postpartumVisit(value: unknown): PostpartumVisit {
  const record = unwrapRecord(value);
  if (!isPostpartumVisit(record)) throw new Error("The postpartum visit response was invalid.");
  return record;
}

function deliveryDate(value: unknown): string | null {
  const records = Array.isArray(value) ? value : value === null ? [] : [value];
  if (records.length === 0) return null;
  if (records.length !== 1) throw new Error("Expected one delivery record for this pregnancy.");
  const record = unwrapRecord(records[0]);
  if (!isObject(record) || typeof record["date"] !== "string")
    throw new Error("The delivery response was invalid.");
  return record["date"];
}

function visitList(value: unknown): PostpartumVisit[] {
  if (!Array.isArray(value)) throw new Error("The postpartum visit list response was invalid.");
  return value.map(postpartumVisit).sort((a, b) => a.date.localeCompare(b.date));
}

function PostpartumPage() {
  const { id } = Route.useParams();
  const { mutate } = useWorkspace();
  const [birthDate, setBirthDate] = useState<string | null>(null);
  const [visits, setVisits] = useState<PostpartumVisit[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [retry, setRetry] = useState(0);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError("");

    const delivery = api<unknown>(`/pregnancies/${encodeURIComponent(id)}/delivery`).catch(
      (cause: unknown) => {
        if (cause instanceof WorkspaceApiError && cause.status === 404) return null;
        throw cause;
      },
    );

    Promise.all([
      delivery,
      api<unknown>(`/pregnancies/${encodeURIComponent(id)}/postpartum-visits`),
    ])
      .then(([deliveryRecord, visitRecords]) => {
        if (!active) return;
        setBirthDate(deliveryDate(deliveryRecord));
        setVisits(visitList(visitRecords));
      })
      .catch((cause: unknown) => {
        if (!active) return;
        setError(cause instanceof Error ? cause.message : "Could not load postpartum care.");
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
    };
  }, [id, retry]);

  function addSavedVisit(result: unknown) {
    try {
      const saved = postpartumVisit(result);
      setVisits((current) =>
        [...current.filter((visit) => visit.id !== saved.id), saved].sort((a, b) =>
          a.date.localeCompare(b.date),
        ),
      );
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "The saved visit could not be displayed.");
    }
  }

  if (loading) {
    return (
      <Panel title="Postpartum care">
        <p className="py-8 text-center text-sm text-muted-foreground">
          Loading postpartum records…
        </p>
      </Panel>
    );
  }

  if (error) {
    return (
      <Panel title="Postpartum care">
        <div className="py-6 text-center">
          <p role="alert" className="text-sm text-destructive">
            {error}
          </p>
          <button className="button secondary mt-4" onClick={() => setRetry((value) => value + 1)}>
            Try again
          </button>
        </div>
      </Panel>
    );
  }

  if (!birthDate) {
    return (
      <Panel>
        <p className="py-8 text-center text-sm text-muted-foreground">
          Postpartum care starts once the birth is recorded.{" "}
          <Link
            to="/clinical/pregnancies/$id/delivery"
            params={{ id }}
            className="font-semibold text-primary hover:underline"
          >
            Record delivery
          </Link>
        </p>
      </Panel>
    );
  }

  const contacts = postnatalContacts(birthDate, visits);
  const statusLabel = { COMPLETED: "Completed", MISSED: "Missed", UPCOMING: "Upcoming" };
  const statusClass = {
    COMPLETED: "border-success bg-success-soft",
    MISSED: "border-destructive bg-critical-soft",
    UPCOMING: "",
  };

  return (
    <div className="space-y-6">
      <Panel title="Postnatal contacts">
        <div className="mb-4">
          <ClinicalAction kind="postpartum" pregnancyId={id} onSaved={addSavedVisit} />
        </div>
        <ol className="grid gap-3 sm:grid-cols-4">
          {contacts.map((contact) => (
            <li
              key={contact.day}
              className={cn("rounded-lg border p-3", statusClass[contact.status])}
            >
              <div className="flex items-center justify-between">
                <p className="text-sm font-semibold">{contact.label}</p>
                {contact.status === "COMPLETED" && <Check className="size-4 text-success" />}
              </div>
              <p className="text-xs text-muted-foreground">
                {format(contact.dueDate, "d MMM yyyy")}
              </p>
              <p className="mt-1 text-xs font-semibold">{statusLabel[contact.status]}</p>
            </li>
          ))}
        </ol>
      </Panel>

      <Panel title="Visit record">
        {visits.length === 0 ? (
          <p className="py-6 text-center text-sm text-muted-foreground">
            No postpartum visits recorded yet.
          </p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead className="text-left text-xs text-muted-foreground">
                <tr>
                  <th className="pb-2">Date</th>
                  <th className="pb-2">BP</th>
                  <th className="pb-2">Temp</th>
                  <th className="pb-2">Uterus</th>
                  <th className="pb-2">Lochia</th>
                  <th className="pb-2">Feeding</th>
                  <th className="pb-2">Mood (EPDS)</th>
                  <th className="pb-2">Family planning</th>
                  <th className="pb-2">By</th>
                </tr>
              </thead>
              <tbody className="divide-y">
                {visits.map((visit) => {
                  const level = epdsLevel(visit.epds);
                  return (
                    <tr key={visit.id}>
                      <td className="py-3">
                        <div className="font-semibold">
                          {format(parseISO(visit.date), "d MMM yyyy")}
                        </div>
                        <div className="text-xs text-muted-foreground">
                          Day {visit.dayAfterBirth}
                        </div>
                      </td>
                      <td>{visit.bp}</td>
                      <td className={visit.temperatureC >= 38 ? "font-semibold text-critical" : ""}>
                        {visit.temperatureC}°C
                      </td>
                      <td>{visit.uterus}</td>
                      <td>{visit.lochia}</td>
                      <td>{visit.breastfeeding}</td>
                      <td>
                        <span className="mr-2 font-semibold">{visit.epds}</span>
                        <StatusBadge
                          status={level}
                          label={{ LOW: "Low", MODERATE: "Follow up", HIGH: "Refer" }[level]}
                        />
                      </td>
                      <td>{visit.contraception ?? "—"}</td>
                      <td className="text-muted-foreground">{visit.provider}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </Panel>
    </div>
  );
}
