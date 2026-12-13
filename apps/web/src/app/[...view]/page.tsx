import { Adhya } from "@/ui/adhya";
import { portalForRole, portalHref, routeExists } from "@/ui/navigation";
import { WorkspaceProvider } from "@/ui/workspace";
import { notFound, redirect } from "next/navigation";
import { readSession } from "../session";

export default async function Page({ params }: { params: Promise<{ view: string[] }> }) {
  const { view } = await params;
  if (!routeExists(view)) notFound();
  const identity = await readSession();
  if (!identity) redirect("/login");
  if (identity.passwordChangeRequired) redirect("/account/password");
  const portal = portalForRole(identity.role);
  if (!portal) notFound();
  if (view[0] !== portal) redirect(portalHref(portal));
  return (
    <WorkspaceProvider key={identity.id} identity={identity}>
      <Adhya portal={portal} screen={view[1] ?? "overview"} record={view[2]} />
    </WorkspaceProvider>
  );
}
