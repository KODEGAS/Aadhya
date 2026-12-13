import { redirect } from "next/navigation";
import { AccountForm } from "@/ui/account-form";
import { workspaceHref } from "@/ui/navigation";
import { readSession } from "../../session";

export default async function Password() {
  const identity = await readSession();
  if (!identity) redirect("/login");
  if (identity.preview) redirect(workspaceHref(identity.role));
  return (
    <AccountForm mode="password" required={identity.passwordChangeRequired} role={identity.role} />
  );
}
