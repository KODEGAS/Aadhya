export const serviceUrls = {
  iam: "ADHYA_IAM_URL",
  clinical: "ADHYA_CLINICAL_URL",
  operations: "ADHYA_CARE_OPS_URL",
} as const;

type Service = keyof typeof serviceUrls;
type Route = readonly [methods: string, pattern: RegExp, service: Service];

const id = "[A-Za-z0-9][A-Za-z0-9.-]{0,79}";
const section =
  "(?:growth|vaccinations|visits|feeding|supplements|assessments|dental|risks|special-care)";
const exact = (path: string) => new RegExp(`^${path}$`);

const routes: readonly Route[] = [
  ["POST", /^auth\/(?:login|logout|password)$/, "iam"],
  ["GET", /^auth\/session$/, "iam"],
  ["GET POST", /^admin\/users$/, "iam"],
  ["PATCH", exact(`admin/users/${id}`), "iam"],
  ["GET", /^admin\/iam-audit$/, "iam"],
  ["GET", /^(?:portal\/summary|admin\/health|reports\/clinic-summary)$/, "clinical"],
  ["POST", /^admin\/clinics$/, "clinical"],
  ["GET POST", /^patients\/mothers$/, "clinical"],
  ["GET", exact(`patients/mothers/${id}`), "clinical"],
  ["POST", exact(`patients/mothers/${id}/pregnancies`), "clinical"],
  ["GET POST", exact(`patients/${id}/medication-requests`), "clinical"],
  ["GET", exact(`pregnancies(?:/${id})?`), "clinical"],
  [
    "GET POST",
    exact(`pregnancies/${id}/(?:observations|ultrasounds|delivery|postpartum-visits)`),
    "clinical",
  ],
  ["GET POST", /^children$/, "clinical"],
  ["GET", exact(`children/${id}/overview`), "clinical"],
  ["GET POST", exact(`children/${id}/(?:chdr|vaccine-forecast|${section})`), "clinical"],
  ["PATCH", exact(`children/${id}/${section}/${id}(?:/verify)?`), "clinical"],
  ["GET", exact(`fhir/Patient/${id}(?:/\\$everything)?`), "clinical"],
  ["GET", /^(?:alerts|notifications(?:\/stream|\/reminders)?|admin\/audit-logs)$/, "operations"],
  ["POST", exact(`alerts/${id}/acknowledge`), "operations"],
  ["GET POST", /^(?:appointments|medication-collections)$/, "operations"],
  ["POST", exact(`appointments/${id}/(?:cancel|complete|no-show|reschedule)`), "operations"],
  ["POST", exact(`medication-collections/${id}/collect`), "operations"],
  ["POST", exact(`(?:children|appointments)/${id}/reminders/acknowledge`), "operations"],
  ["POST", /^chdr\/tasks$/, "operations"],
];

export function routeOwner(method: string, segments: readonly string[]) {
  const path = segments.join("/");
  return routes.find(
    ([methods, pattern]) => methods.split(" ").includes(method) && pattern.test(path),
  )?.[2];
}

export function previewOnlyRoute(method: string, segments: readonly string[]) {
  const path = segments.join("/");
  return (
    (method === "POST" && path === "medications") ||
    (method === "PATCH" && exact(`(?:appointments/${id}|medications/${id}/collection)`).test(path))
  );
}
