import { redirect } from "next/navigation";
import { headers } from "next/headers";
import { AccountForm } from "@/ui/account-form";
import { workspaceHref } from "@/ui/navigation";
import { readSession } from "../session";
import { localPreview } from "../local-preview";

export default async function Login() {
  const identity = await readSession();
  if (identity)
    redirect(identity.passwordChangeRequired ? "/account/password" : workspaceHref(identity.role));
  return <AccountForm mode="login" previewEnabled={!!localPreview(await headers())} />;
}
