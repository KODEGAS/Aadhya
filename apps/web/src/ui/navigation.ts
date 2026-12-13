export const portals = {
  mother: {
    label: "Mother portal",
    short: "Mother",
    role: "Mother / Patient",
    pages: {
      overview: "Overview",
      pregnancy: "Pregnancy journey",
      appointments: "Appointments",
      medicines: "Medicines",
      child: "Family CHDR",
    },
  },
  clinical: {
    label: "Clinical portal",
    short: "Clinical",
    role: "Doctor / Nurse",
    pages: {
      overview: "Overview",
      patients: "Patient registry",
      pregnancies: "Pregnancies",
      alerts: "Alerts & triage",
      clinics: "Clinics",
      reports: "Reports",
    },
  },
  midwife: {
    label: "Midwife portal",
    short: "Midwife",
    role: "Public health midwife",
    pages: {
      overview: "Worklist",
      children: "Child registry",
      register: "Register child",
      reminders: "Reminders",
    },
  },
  admin: {
    label: "Admin portal",
    short: "Admin",
    role: "Administrator",
    pages: { overview: "Platform overview", users: "Users & roles", audit: "Audit log" },
  },
} as const;

export type Portal = keyof typeof portals;
export function portalForRole(role: string): Portal | null {
  switch (role) {
    case "PATIENT":
      return "mother";
    case "DOCTOR":
    case "NURSE":
      return "clinical";
    case "MIDWIFE":
      return "midwife";
    case "ADMIN":
      return "admin";
    default:
      return null;
  }
}

export function portalHref(portal: Portal, page = "overview") {
  return page === "overview" ? `/${portal}` : `/${portal}/${page}`;
}

export function workspaceHref(role: string) {
  const portal = portalForRole(role);
  return portal ? portalHref(portal) : "/";
}

export function routeExists(path: string[]) {
  const [portal = "mother", page = "overview", record] = path;
  if (!Object.hasOwn(portals, portal)) return false;
  if (path.length > 3 || !Object.hasOwn(portals[portal as Portal].pages, page)) return false;
  if (!record) return true;
  return (
    (portal === "clinical" && ["patients", "pregnancies"].includes(page)) ||
    (portal === "midwife" && page === "children") ||
    (portal === "mother" && page === "child")
  );
}
