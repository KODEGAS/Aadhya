import { randomUUID } from "node:crypto";
import type { NextRequest } from "next/server";

type Context = { params: Promise<{ segments: string[] }> };
const permitted = new Set([
  "auth",
  "admin",
  "demo",
  "portal",
  "patients",
  "pregnancies",
  "children",
  "appointments",
  "medications",
  "alerts",
  "notifications",
  "fhir",
  "reports",
]);

async function gateway(request: NextRequest, { params }: Context) {
  const { segments } = await params;
  const [domain, action] = segments;
  if (
    !domain ||
    !permitted.has(domain) ||
    segments.some((part) => !/^[A-Za-z0-9_$.-]+$/.test(part) || part === "." || part === "..")
  ) {
    return Response.json({ message: "Unknown demo API route." }, { status: 404 });
  }
  const key = process.env["ADHYA_DEMO_GATEWAY_KEY"];
  if (!key)
    return Response.json(
      { message: "The integrated demo API is not configured." },
      { status: 503 },
    );
  const write = request.method !== "GET";
  if (write) {
    const origin = request.headers.get("origin");
    const expectedOrigin = process.env["ADHYA_DEMO_WEB_ORIGIN"] ?? request.nextUrl.origin;
    const loopbackAlias =
      expectedOrigin === "http://127.0.0.1:3000" && origin === "http://localhost:3000";
    if (origin !== expectedOrigin && !loopbackAlias)
      return Response.json(
        { message: "This command must originate in the demo portal." },
        { status: 403 },
      );
    if (!request.headers.get("content-type")?.startsWith("application/json"))
      return Response.json({ message: "Send this command as JSON." }, { status: 415 });
  }
  const isIam =
    domain === "auth" || (domain === "admin" && ["users", "iam-audit"].includes(action ?? ""));
  const upstream = new URL(
    `/api/v1/${segments.map(encodeURIComponent).join("/")}${request.nextUrl.search}`,
    isIam
      ? (process.env["ADHYA_IAM_URL"] ?? "http://127.0.0.1:8081")
      : (process.env["ADHYA_API_URL"] ?? "http://127.0.0.1:8080"),
  );
  const requestId = randomUUID();
  const headers = new Headers({ "X-Adhya-Gateway": key, "X-Request-Id": requestId });
  const cookie = request.cookies.get("ADHYA_DEMO");
  if (cookie) headers.set("Cookie", `ADHYA_DEMO=${cookie.value}`);
  const authorization = request.headers.get("authorization");
  if (authorization && /^Bearer [\w.-]{30,4000}$/.test(authorization))
    headers.set("Authorization", authorization);
  if (write) {
    headers.set("Content-Type", "application/json");
    const idempotency = request.headers.get("idempotency-key") ?? requestId;
    if (!/^[a-zA-Z0-9._-]{1,80}$/.test(idempotency))
      return Response.json({ message: "Invalid command key." }, { status: 400 });
    headers.set("Idempotency-Key", idempotency);
  }
  try {
    const body = write ? await request.text() : undefined;
    if (body && body.length > 48_000)
      return Response.json(
        { message: "This demo command exceeds the size limit." },
        { status: 413 },
      );
    const response = await fetch(upstream, {
      method: request.method,
      headers,
      ...(body !== undefined && { body }),
      cache: "no-store",
      redirect: "manual",
      signal: AbortSignal.timeout(18_000),
    });
    const outgoing = new Headers({ "Cache-Control": "no-store", "X-Request-Id": requestId });
    const type = response.headers.get("content-type");
    if (type) outgoing.set("Content-Type", type);
    if (isIam)
      for (const setCookie of response.headers.getSetCookie())
        outgoing.append("Set-Cookie", setCookie);
    return new Response(response.body, { status: response.status, headers: outgoing });
  } catch {
    return Response.json(
      { message: "The demo service is temporarily unavailable.", requestId },
      { status: 503 },
    );
  }
}

export const GET = gateway;
export const POST = gateway;
export const PATCH = gateway;
