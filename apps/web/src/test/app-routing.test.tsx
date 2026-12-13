import { QueryClient } from "@tanstack/react-query";
import { createRouter, rootRouteId } from "@tanstack/react-router";
import { describe, expect, it } from "vitest";

import { routeTree } from "@/routeTree.gen";

// Match routes without running loaders or rendering: loaders may need a server or
// network the test run lacks, and jsdom never loads the stylesheets React waits on.
describe("App routing", () => {
  it("matches a page for / instead of falling back to not found", () => {
    const router = createRouter({ routeTree, context: { queryClient: new QueryClient() } });

    const matches = router.matchRoutes("/");

    expect(matches.at(-1)?.routeId).not.toBe(rootRouteId);
  });

  it("matches the clinical dashboard at /clinical", () => {
    const router = createRouter({ routeTree, context: { queryClient: new QueryClient() } });

    const matches = router.matchRoutes("/clinical");

    expect(matches.map((m) => m.routeId)).toContain("/clinical/");
  });

  it.each([
    ["/portal", "/portal/"],
    ["/portal/children/c1", "/portal/children/$id"],
    ["/midwife", "/midwife/"],
    ["/midwife/children/register", "/midwife/children/register"],
    ["/midwife/children/demo", "/midwife/children/$id"],
    ["/clinical/patients", "/clinical/patients/"],
    ["/clinical/patients/m1", "/clinical/patients/$id"],
    ["/clinical/reports", "/clinical/reports"],
    ["/admin", "/admin/"],
    ["/admin/audit-logs", "/admin/audit-logs"],
  ])("matches %s to %s", (path, routeId) => {
    const router = createRouter({ routeTree, context: { queryClient: new QueryClient() } });
    expect(router.matchRoutes(path).at(-1)?.routeId).toBe(routeId);
  });
});
