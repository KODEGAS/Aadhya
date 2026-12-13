import { NextResponse, type NextRequest } from "next/server";
import { portalForRole, type Portal } from "@/ui/navigation";
import {
  localPreview,
  previewCookieName,
  validSessionCookie,
  workspaceCookieName,
} from "@/app/local-preview";
import type { Identity } from "@/app/session";

const roles = new Set<string>(["mother", "clinical", "midwife", "admin"] satisfies Portal[]);

export async function POST(request: NextRequest) {
  const preview = localPreview(request.headers);
  if (!preview)
    return NextResponse.json({ message: "Local sign-in is unavailable." }, { status: 404 });
  if (request.headers.get("origin") !== preview.origin)
    return NextResponse.json({ message: "Open sign-in from the Adhya portal." }, { status: 403 });

  const input = await request.json().catch(() => null);
  const role = input?.role;
  if (typeof role !== "string" || !roles.has(role))
    return NextResponse.json({ message: "Select a care role to continue." }, { status: 400 });

  try {
    const headers = new Headers({
      "X-Adhya-Gateway": preview.key,
      "Content-Type": "application/json",
    });
    const previous = request.cookies.get(previewCookieName)?.value;
    if (validSessionCookie(previous)) headers.set("Cookie", `${previewCookieName}=${previous}`);
    const result = await fetch(new URL("/api/v1/auth/demo-session", preview.iam), {
      method: "POST",
      headers,
      body: JSON.stringify({ role }),
      cache: "no-store",
      redirect: "manual",
      signal: AbortSignal.timeout(5000),
    });
    if (!result.ok) throw new Error("Could not start preview");
    const identity: Identity = await result.json();
    const cookie = result.headers
      .getSetCookie()
      .find((value) => value.startsWith(`${previewCookieName}=`))
      ?.split(";")[0]
      ?.slice(previewCookieName.length + 1);
    if (!validSessionCookie(cookie) || portalForRole(identity.role) !== role)
      throw new Error("Unexpected preview session");

    const response = NextResponse.json(
      { role: identity.role },
      { headers: { "Cache-Control": "no-store" } },
    );
    response.cookies.set(previewCookieName, cookie, {
      httpOnly: true,
      sameSite: "strict",
      path: "/",
    });
    response.cookies.delete(workspaceCookieName);
    return response;
  } catch {
    return NextResponse.json(
      { message: "The local workspace is unavailable. Try again." },
      { status: 503 },
    );
  }
}
