import { createFileRoute, Link } from "@tanstack/react-router";
import { PageHeader, Panel, StatusBadge } from "@/components/layout/app-shell";
import { acknowledge, useDB } from "@/lib/chdr/store";
import { notifications } from "@/lib/chdr/rules";
import { Button } from "@/components/ui/button";

export const Route = createFileRoute("/midwife/notifications")({ component: Notifications });
function Notifications() {
  const db = useDB();
  const rows = notifications(db);
  return (
    <>
      <PageHeader
        title="Notifications and follow-ups"
        subtitle="Derived reminders for midwife review."
      />
      <Panel>
        <ul className="divide-y">
          {rows.map((n) => (
            <li key={n.key} className="flex flex-wrap items-center justify-between gap-3 py-3">
              <div>
                <p className="font-semibold">
                  <Link
                    to="/midwife/children/$id"
                    params={{ id: n.childId }}
                    className="text-primary hover:underline"
                  >
                    {n.childName}
                  </Link>{" "}
                  · {n.detail}
                </p>
                <p className="text-xs text-muted-foreground">
                  {n.type} · {n.date} · For {n.recipients.join(", ")}
                </p>
              </div>
              <div className="flex items-center gap-2">
                <StatusBadge status={n.severity} />
                <Button size="sm" variant="outline" onClick={() => acknowledge(n.key)}>
                  Acknowledge
                </Button>
              </div>
            </li>
          ))}
        </ul>
        {rows.length === 0 && (
          <p className="py-8 text-center text-sm text-muted-foreground">
            No current notifications.
          </p>
        )}
      </Panel>
    </>
  );
}
