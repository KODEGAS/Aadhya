import { cookies, headers } from "next/headers";
import type { User } from "@/lib/demo/fixtures";
import {
  localPreview,
  previewCookieName,
  validSessionCookie,
  workspaceCookieName,
} from "./local-preview";

export type Identity = User & {
  patientId: string | null;
  patientOpd: string | null;
  passwordChangeRequired: boolean;
  preview?: boolean;
};

export async function readSession(): Promise<Identity | null> {
  const store = await cookies();
  const session = store.get(workspaceCookieName)?.value;
  if (!validSessionCookie(session)) {
    const sample = store.get(previewCookieName)?.value;
    if (!validSessionCookie(sample)) return null;
    const preview = localPreview(await headers());
    if (!preview) return null;
    try {
      const identity = await fetchIdentity(preview.iam, preview.key, previewCookieName, sample);
      return identity
        ? { ...identity, patientOpd: null, passwordChangeRequired: false, preview: true }
        : null;
    } catch {
      return null;
    }
  }
  const key = process.env["ADHYA_GATEWAY_KEY"];
  if (!key) throw new Error("Adhya identity is unavailable.");
  const base = process.env["ADHYA_IAM_URL"] ?? "http://127.0.0.1:8081";
  return fetchIdentity(base, key, workspaceCookieName, session);
}

async function fetchIdentity(
  base: string | URL,
  key: string,
  name: string,
  session: string,
): Promise<Identity | null> {
  const response = await fetch(new URL("/api/v1/auth/session", base), {
    headers: { "X-Adhya-Gateway": key, Cookie: `${name}=${session}` },
    cache: "no-store",
    redirect: "manual",
    signal: AbortSignal.timeout(4500),
  });
  if (response.status === 401) return null;
  if (!response.ok) throw new Error("Adhya identity is unavailable.");
  return response.json();
}
