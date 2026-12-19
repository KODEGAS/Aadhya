import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";
import { GET, POST } from "@/app/api/v1/[...segments]/route";
import { routeOwner } from "@/app/api/v1/routes";

const origin = "http://localhost:3000";
const session = "ADHYA_SESSION=syntheticsession00000";

function call(path: string, options?: RequestInit) {
  const segments = path.split("/");
  const request = new NextRequest(new URL("/api/v1/" + path, origin), options);
  return (options?.method === "POST" ? POST : GET)(request, {
    params: Promise.resolve({ segments }),
  });
}

beforeEach(() => {
  vi.stubEnv("ADHYA_GATEWAY_KEY", "synthetic-gateway-key-for-verification");
  vi.stubEnv("ADHYA_WEB_ORIGIN", origin);
  vi.stubEnv("ADHYA_IAM_URL", "http://iam.test");
  vi.stubEnv("ADHYA_CLINICAL_URL", "http://clinical.test");
  vi.stubEnv("ADHYA_CARE_OPS_URL", "http://ops.test");
  vi.stubEnv("ADHYA_API_URL", "http://compatibility.test");
});

afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
});

describe("workspace gateway", () => {
  it.each([
    ["GET", "auth/session", "iam"],
    ["PATCH", "admin/users/a-user", "iam"],
    ["GET", "portal/summary", "clinical"],
    ["GET", "fhir/Patient/a-child/$everything", "clinical"],
    ["POST", "pregnancies/a-pregnancy/delivery", "clinical"],
    ["PATCH", "children/a-child/assessments/an-entry/verify", "clinical"],
    ["POST", "patients/a-patient/medication-requests", "clinical"],
    ["POST", "medication-collections/a-slot/collect", "operations"],
    ["POST", "children/a-child/reminders/acknowledge", "operations"],
    ["GET", "reports/clinic-summary", "clinical"],
    ["POST", "auth/token", undefined],
    ["GET", "internal/workspace/assignment", undefined],
    ["GET", "fhir/Observation/a-result", undefined],
    ["GET", "children/a-child/not-a-section", undefined],
  ])("routes %s %s", (method, path, owner) => {
    expect(routeOwner(method, path.split("/"))).toBe(owner);
  });

  it("forwards write metadata and never forwards an operations cookie", async () => {
    const upstream = vi.fn(
      async () =>
        new Response("{}", {
          status: 201,
          headers: {
            "Content-Type": "application/json",
            "Set-Cookie": "upstream=synthetic",
          },
        }),
    );
    vi.stubGlobal("fetch", upstream);
    const response = await call("appointments", {
      method: "POST",
      headers: {
        Origin: origin,
        Cookie: session,
        "Content-Type": "application/json",
        "Idempotency-Key": "test-command",
      },
      body: "{}",
    });
    expect(response.status).toBe(201);
    expect(response.headers.has("set-cookie")).toBe(false);
    const [url, settings] = upstream.mock.calls[0] as unknown as [URL, RequestInit];
    expect(url.origin).toBe("http://ops.test");
    const headers = new Headers(settings.headers);
    expect(headers.get("cookie")).toBe(session);
    expect(headers.get("idempotency-key")).toBe("test-command");
    expect(headers.get("x-request-id")).toBe(response.headers.get("x-request-id"));
  });

  it("fails closed for unknown routes and missing services", async () => {
    const upstream = vi.fn();
    vi.stubGlobal("fetch", upstream);
    vi.stubEnv("ADHYA_CLINICAL_URL", undefined);
    expect((await call("children")).status).toBe(503);
    expect((await call("admin/internal")).status).toBe(404);
    expect(upstream).not.toHaveBeenCalled();
  });

  it("rejects invalid browser mutations before contacting a service", async () => {
    const upstream = vi.fn();
    vi.stubGlobal("fetch", upstream);
    const valid = { Origin: origin, "Content-Type": "application/json" };
    const post = (headers: HeadersInit, body = "{}") =>
      call("appointments", { method: "POST", headers, body });
    expect((await post({ ...valid, Origin: "https://unrelated.test" })).status).toBe(403);
    expect((await post({ ...valid, "Content-Type": "text/plain" })).status).toBe(415);
    expect((await post({ ...valid, "Idempotency-Key": "bad key" })).status).toBe(400);
    expect((await post(valid, "[]")).status).toBe(400);
    expect((await post(valid, JSON.stringify({ input: "x".repeat(48_000) }))).status).toBe(413);
    expect(upstream).not.toHaveBeenCalled();
  });

  it("keeps IAM cookies and returns a safe error on a dependency timeout", async () => {
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValueOnce(new Response("{}", { headers: { "Set-Cookie": session } }))
        .mockRejectedValueOnce(new DOMException("private address", "TimeoutError")),
    );
    expect((await call("auth/session")).headers.get("set-cookie")).toBe(session);
    const response = await call("portal/summary");
    expect(response.status).toBe(503);
    expect(await response.text()).not.toContain("private address");
  });
});
