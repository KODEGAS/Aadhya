export const portals = {
  mother: {
    label: "Mother portal",
    short: "Mother",
    person: "Kamala Perera",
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
    person: "Dr. Asela Ranasinghe",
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
    person: "N. Jayawardena",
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
    person: "Ruwan Dissanayake",
    role: "Administrator",
    pages: { overview: "Platform overview", users: "Users & roles", audit: "Audit log" },
  },
} as const;

export type Portal = keyof typeof portals;
export const portalKeys = Object.keys(portals) as Portal[];

export function portalHref(portal: Portal, page = "overview") {
  return page === "overview" ? `/${portal}` : `/${portal}/${page}`;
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
