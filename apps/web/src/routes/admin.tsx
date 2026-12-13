import { createFileRoute } from "@tanstack/react-router";
import { LayoutDashboard, ScrollText, Users } from "lucide-react";
import { AppShell } from "@/components/layout/app-shell";

export const Route = createFileRoute("/admin")({
  component: () => (
    <AppShell
      portalLabel="Administration"
      user={{ name: "Ruwan Dissanayake", role: "System administrator" }}
      nav={[
        { to: "/admin", label: "Overview", icon: LayoutDashboard, exact: true },
        { to: "/admin/users", label: "Users & roles", icon: Users },
        { to: "/admin/audit-logs", label: "Audit log", icon: ScrollText },
      ]}
    />
  ),
});
