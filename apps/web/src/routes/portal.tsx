import { createFileRoute } from "@tanstack/react-router";
import { Baby, Calendar, Home, Pill, Sprout } from "lucide-react";
import { AppShell } from "@/components/layout/app-shell";

export const Route = createFileRoute("/portal")({
  component: () => (
    <AppShell
      portalLabel="Mother portal"
      user={{ name: "Kamala Perera", role: "Patient" }}
      alertCount={1}
      nav={[
        { to: "/portal", label: "Home", icon: Home, exact: true },
        { to: "/portal/pregnancy", label: "My pregnancy", icon: Sprout },
        { to: "/portal/appointments", label: "Appointments", icon: Calendar },
        { to: "/portal/medications", label: "Medicines", icon: Pill },
        { to: "/portal/children/c1", label: "Senuli", icon: Baby },
      ]}
    />
  ),
});
