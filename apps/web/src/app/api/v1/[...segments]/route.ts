import { randomUUID } from "node:crypto";
import type { NextRequest } from "next/server";
import { URL } from "node:url";
import { previewOnlyRoute, routeOwner, serviceUrls } from "../routes";
import {
  localPreview,
  previewCookieName,
  validSessionCookie,
  workspaceCookieName,
} from "@/app/local-preview";

type Context = { params: Promise<{ segments: string[] }> };
const maxBodyBytes = 48_000;

async function commandBody(request: NextRequest) {
  const reader = request.body?.getReader();
  if (!reader) return "";
  const decoder = new TextDecoder("utf-8", { fatal: true });
  let body = "";
  let bytes = 0;
  try {
    while (true) {
      const chunk = await reader.read();
      if (chunk.done) return body + decoder.decode();
      bytes += chunk.value.length;
      if (bytes > maxBodyBytes) {
        await reader.cancel();
        return null;
      }
      body += decoder.decode(chunk.value, { stream: true });
    }
  } finally {
    reader.releaseLock();
  }
}

async function gateway(request: NextRequest, { params }: Context) {
  const { segments } = await params;
  const [domain, action] = segments;
  if (segments.some((part) => !/^[A-Za-z0-9_$.-]+$/.test(part) || part === "." || part === "..")) {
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
  const owner = routeOwner(request.method, segments);
  if (!owner && !(preview && previewOnlyRoute(request.method, segments))) {
    return Response.json({ message: "Unknown API route." }, { status: 404 });
  }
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
    const expected = URL.parse(allowed);
    if (!expected || !["http:", "https:"].includes(expected.protocol))
      return Response.json({ message: "Adhya services are not configured." }, { status: 503 });
    const alias =
      expected.protocol === "http:" && ["127.0.0.1", "localhost"].includes(expected.hostname)
        ? `http://${expected.hostname === "localhost" ? "127.0.0.1" : "localhost"}${expected.port ? `:${expected.port}` : ""}`
        : null;
    if (origin !== expected.origin && !(alias && origin === alias))
      return Response.json(
        { message: "This command must originate in the Adhya portal." },
        { status: 403 },
      );
    if (
      request.headers.get("content-type")?.split(";", 1)[0]?.trim().toLowerCase() !==
      "application/json"
    )
      return Response.json({ message: "Send this command as JSON." }, { status: 415 });
  }
  const isIam = owner === "iam";
  const configured = owner ? process.env[serviceUrls[owner]] : undefined;
  const serviceBase = preview ? (isIam ? preview.iam : preview.api) : URL.parse(configured ?? "");
  if (
    !serviceBase ||
    !["http:", "https:"].includes(serviceBase.protocol) ||
    serviceBase.username ||
    serviceBase.password
  ) {
    return Response.json({ message: "Adhya services are not configured." }, { status: 503 });
  }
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
    const body = write ? await commandBody(request) : undefined;
    if (body === null)
      return Response.json({ message: "This command exceeds the size limit." }, { status: 413 });
    if (body !== undefined) {
      try {
        const value: unknown = JSON.parse(body);
        if (!value || typeof value !== "object" || Array.isArray(value)) throw new Error();
      } catch {
        return Response.json({ message: "Send a JSON object.", requestId }, { status: 400 });
      }
    }
    const response = await fetch(upstream, {
      method: request.method,
      headers,
      ...(body !== undefined && { body }),
      cache: "no-store",
      redirect: "manual",
      signal: AbortSignal.timeout(18_000),
    });
    if (response.status >= 500 || (response.status >= 300 && response.status < 400)) {
      return Response.json(
        { message: "The Adhya service is temporarily unavailable.", requestId },
        { status: 503 },
      );
    }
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
