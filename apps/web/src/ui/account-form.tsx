"use client";

import Image from "next/image";
import Link from "next/link";
import {
  ArrowRightIcon,
  BabyIcon,
  CaretDownIcon,
  FirstAidKitIcon,
  ShieldCheckIcon,
  SignOutIcon,
  StethoscopeIcon,
} from "@phosphor-icons/react";
import { useState, type FormEvent } from "react";
import { api, WorkspaceApiError } from "./workspace";
import { workspaceHref, type Portal } from "./navigation";
import type { Identity } from "@/app/session";

const quickRoles = [
  { portal: "mother", name: "Mother / Patient", icon: BabyIcon },
  { portal: "clinical", name: "Doctor / Nurse", icon: StethoscopeIcon },
  { portal: "midwife", name: "Midwife / PHM", icon: FirstAidKitIcon },
  { portal: "admin", name: "Admin", icon: ShieldCheckIcon },
] as const;

export function AccountForm({
  mode,
  required = false,
  role,
  previewEnabled = false,
}: {
  mode: "login" | "password";
  required?: boolean;
  role?: string;
  previewEnabled?: boolean;
}) {
  const signingIn = mode === "login";
  const title = signingIn ? "Sign in to Adhya" : "Change your password";
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const quickSignIn = signingIn && previewEnabled;

  async function openRole(portal: Portal) {
    setBusy(true);
    setMessage("");
    try {
      const account = await api<Pick<Identity, "role">>("/local-preview", "POST", { role: portal });
      window.location.replace(workspaceHref(account.role));
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "Please try again.");
      setBusy(false);
    }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const fields = new FormData(event.currentTarget);
    const currentPassword = String(fields.get("currentPassword") ?? "");
    const newPassword = String(fields.get("newPassword") ?? "");
    if (!signingIn && newPassword !== fields.get("confirmPassword")) {
      setMessage("The new passwords do not match.");
      return;
    }
    setBusy(true);
    setMessage("");
    try {
      const identity = signingIn
        ? await api<Identity>("/auth/login", "POST", {
            email: String(fields.get("email") ?? "").trim(),
            password: currentPassword,
          })
        : await api<Identity>("/auth/password", "POST", { currentPassword, newPassword });
      window.location.replace(
        identity.passwordChangeRequired ? "/account/password" : workspaceHref(identity.role),
      );
    } catch (error) {
      if (!signingIn && error instanceof WorkspaceApiError && error.status === 401) {
        window.location.replace("/login");
        return;
      }
      setMessage(error instanceof Error ? error.message : "Please try again.");
      setBusy(false);
    }
  }

  async function signOut() {
    setBusy(true);
    try {
      await api("/auth/logout", "POST");
      window.location.replace("/login");
    } catch (error) {
      if (error instanceof WorkspaceApiError && error.status === 401)
        window.location.replace("/login");
      else {
        setMessage("Could not sign out. Try again.");
        setBusy(false);
      }
    }
  }

  const credentialsForm = (
    <form className="app-form" onSubmit={(event) => void submit(event)}>
      {signingIn && (
        <label>
          Email
          <input type="email" name="email" autoComplete="username" maxLength={254} required />
        </label>
      )}
      <label>
        {signingIn ? "Password" : "Current password"}
        <input
          name="currentPassword"
          type="password"
          autoComplete="current-password"
          maxLength={128}
          required
        />
      </label>
      {!signingIn && (
        <>
          <label>
            New password
            <input
              name="newPassword"
              type="password"
              autoComplete="new-password"
              minLength={15}
              maxLength={128}
              required
            />
          </label>
          <label>
            Confirm new password
            <input
              name="confirmPassword"
              type="password"
              autoComplete="new-password"
              minLength={15}
              maxLength={128}
              required
            />
          </label>
        </>
      )}
      {message && !quickSignIn && (
        <p className="form-error" role="alert">
          {message}
        </p>
      )}
      <button className="button primary" type="submit" disabled={busy}>
        {signingIn ? "Sign in" : "Save new password"} <ArrowRightIcon />
      </button>
    </form>
  );

  return (
    <main className="account-shell">
      <section className="panel account-panel" aria-labelledby="account-title">
        <Link href="/" className="inline-block" aria-label="Adhya home">
          <Image
            className="account-logo"
            src="/assets/aadhya-logo.webp"
            width={72}
            height={91}
            alt=""
            priority
          />
        </Link>
        <header className="page-heading">
          <div>
            <h1 id="account-title">{title}</h1>
            <p>
              {quickSignIn
                ? "Choose a role to open a local workspace with sample records."
                : signingIn
                  ? "Use the account provided by your clinic or administrator."
                  : required
                    ? "Choose a new password before opening your workspace."
                    : "Use at least 15 characters for your new password."}
            </p>
          </div>
        </header>
        {quickSignIn ? (
          <>
            <div className="account-role-grid" aria-busy={busy}>
              {quickRoles.map(({ portal, name, icon: Icon }) => (
                <button
                  type="button"
                  className="account-role"
                  key={portal}
                  disabled={busy}
                  onClick={() => void openRole(portal)}
                >
                  <Icon size={24} weight="duotone" />
                  <span>{name}</span>
                  <ArrowRightIcon className="account-role-arrow" size={15} />
                </button>
              ))}
            </div>
            {message && (
              <p className="form-error account-role-error" role="alert">
                {message}
              </p>
            )}
            <details className="account-credentials">
              <summary>
                Sign in with an account <CaretDownIcon size={16} />
              </summary>
              {credentialsForm}
            </details>
          </>
        ) : (
          credentialsForm
        )}
        {!signingIn && (
          <div className="account-actions">
            {!required && (
              <Link href={workspaceHref(role ?? "")} className="text-link">
                Back to workspace
              </Link>
            )}
            <button className="button subtle" onClick={() => void signOut()} disabled={busy}>
              <SignOutIcon /> Sign out
            </button>
          </div>
        )}
      </section>
      <div className="account-illustration" aria-hidden="true">
        <Image src="/assets/maternal-hero.webp" width={493} height={334} alt="" priority />
      </div>
    </main>
  );
}
