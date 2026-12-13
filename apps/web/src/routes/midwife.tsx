import { createFileRoute } from "@tanstack/react-router";
import { Baby, Bell, FileText, Home, Users } from "lucide-react";
import { AppShell } from "@/components/layout/app-shell";
import { notifications } from "@/lib/chdr/rules";
import { useDB } from "@/lib/chdr/store";

export const Route = createFileRoute("/midwife")({
  component: MidwifeLayout,
});

function MidwifeLayout() {
  const db = useDB();
  const unread = notifications(db).length;
  return (
    <AppShell
      portalLabel="Midwife portal"
      user={{ name: "Assigned PHM", role: "Public Health Midwife" }}
      alertCount={unread}
      nav={[
        { to: "/midwife", label: "Dashboard", icon: Home, exact: true },
        { to: "/midwife/children", label: "Child registry", icon: Users },
        { to: "/midwife/children/register", label: "Register child", icon: Baby },
        { to: "/midwife/notifications", label: "Notifications", icon: Bell },
        { to: "/midwife/reports", label: "Reports", icon: FileText },
      ]}
    />
  );
}
