import { randomUUID } from "node:crypto";
import type { NextRequest } from "next/server";
import {
  localPreview,
  previewCookieName,
  validSessionCookie,
  workspaceCookieName,
} from "@/app/local-preview";

type Context = { params: Promise<{ segments: string[] }> };
const permitted = new Set([
  "auth",
  "admin",
  "portal",
  "patients",
  "pregnancies",
  "children",
  "appointments",
  "medications",
  "medication-collections",
  "alerts",
  "notifications",
  "fhir",
  "reports",
]);
const browserAuth = new Set(["login", "session", "logout", "password"]);

async function gateway(request: NextRequest, { params }: Context) {
  const { segments } = await params;
  const [domain, action] = segments;
  if (
    !domain ||
    !permitted.has(domain) ||
    (domain === "auth" && (segments.length !== 2 || !browserAuth.has(action ?? ""))) ||
    segments.some((part) => !/^[A-Za-z0-9_$.-]+$/.test(part) || part === "." || part === "..")
  ) {
    return Response.json({ message: "Unknown API route." }, { status: 404 });
  }
  const workspaceSession = request.cookies.get(workspaceCookieName)?.value;
  const previewSession = request.cookies.get(previewCookieName)?.value;
  const preview =
    !validSessionCookie(workspaceSession) &&
    validSessionCookie(previewSession) &&
    !(domain === "auth" && action === "login")
      ? localPreview(request.headers)
      : null;
  if (preview && domain === "auth" && action === "password")
    return Response.json(
      { message: "Password settings are available for provisioned accounts." },
      { status: 403 },
    );
  const key = preview?.key ?? process.env["ADHYA_GATEWAY_KEY"];
  if (!key)
    return Response.json({ message: "Adhya services are not configured." }, { status: 503 });
  const write = request.method !== "GET";
  if (write) {
    const origin = request.headers.get("origin");
    const allowed = process.env["ADHYA_WEB_ORIGIN"] ?? "http://localhost:3000";
    const expected = new URL(allowed);
    const alias =
      expected.protocol === "http:" && ["127.0.0.1", "localhost"].includes(expected.hostname)
        ? `http://${expected.hostname === "localhost" ? "127.0.0.1" : "localhost"}${expected.port ? `:${expected.port}` : ""}`
        : null;
    if (origin !== expected.origin && !(alias && origin === alias))
      return Response.json(
        { message: "This command must originate in the Adhya portal." },
        { status: 403 },
      );
    if (!request.headers.get("content-type")?.startsWith("application/json"))
      return Response.json({ message: "Send this command as JSON." }, { status: 415 });
  }
  const isIam =
    domain === "auth" || (domain === "admin" && ["users", "iam-audit"].includes(action ?? ""));
  const operationalChild = domain === "children" && segments.includes("reminders");
  const isCareOps =
    (domain === "alerts" ||
      domain === "notifications" ||
      domain === "appointments" ||
      domain === "medications" ||
      domain === "medication-collections" ||
      operationalChild) &&
    !!process.env["ADHYA_CARE_OPS_URL"];
  const clinicalConfigured = !!process.env["ADHYA_CLINICAL_URL"];
  const isClinical =
    domain === "patients" ||
    domain === "pregnancies" ||
    domain === "fhir" ||
    (clinicalConfigured &&
      (domain === "portal" ||
        domain === "reports" ||
        (domain === "admin" && ["clinics", "health"].includes(action ?? "")) ||
        (domain === "children" && !operationalChild)));
  if (!preview && !isIam && !isCareOps && !isClinical)
    return Response.json({ message: "Unknown API route." }, { status: 404 });
  const serviceBase = preview
    ? isIam
      ? preview.iam
      : preview.api
    : isIam
      ? new URL(process.env["ADHYA_IAM_URL"] ?? "http://127.0.0.1:8081")
      : isCareOps
        ? new URL(process.env["ADHYA_CARE_OPS_URL"]!)
        : new URL(process.env["ADHYA_CLINICAL_URL"]!);
  const upstream = new URL(
    `/api/v1/${segments.map(encodeURIComponent).join("/")}${request.nextUrl.search}`,
    serviceBase,
  );
  const requestId = randomUUID();
  const headers = new Headers({ "X-Adhya-Gateway": key, "X-Request-Id": requestId });
  const cookie = preview ? previewSession : workspaceSession;
  if (validSessionCookie(cookie))
    headers.set("Cookie", `${preview ? previewCookieName : workspaceCookieName}=${cookie}`);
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
      return Response.json({ message: "This command exceeds the size limit." }, { status: 413 });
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
    const retry = response.headers.get("retry-after");
    if (retry) outgoing.set("Retry-After", retry);
    if (isIam)
      for (const setCookie of response.headers.getSetCookie())
        outgoing.append("Set-Cookie", setCookie);
    if (
      domain === "auth" &&
      response.ok &&
      (action === "login" || (preview && action === "logout"))
    )
      outgoing.append(
        "Set-Cookie",
        `${previewCookieName}=; Path=/; Max-Age=0; HttpOnly; SameSite=Strict`,
      );
    return new Response(response.body, { status: response.status, headers: outgoing });
  } catch {
    return Response.json(
      { message: "The Adhya service is temporarily unavailable.", requestId },
      { status: 503 },
    );
  }
}

export const GET = gateway;
export const POST = gateway;
export const PATCH = gateway;
