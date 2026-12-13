"use client";

import Link from "next/link";
import { useEffect, useState, type FormEvent } from "react";
import {
  ActivityIcon,
  ArrowClockwiseIcon,
  ClipboardTextIcon,
  DownloadSimpleIcon,
  HeartbeatIcon,
  MagnifyingGlassIcon,
  PencilSimpleIcon,
  PlusIcon,
  ShieldCheckIcon,
  UserMinusIcon,
  UserPlusIcon,
  UsersIcon,
} from "@phosphor-icons/react";
import type { Role, User } from "@/lib/demo/fixtures";
import {
  Card,
  csv,
  date,
  downloadText,
  Drawer,
  Heading,
  IconTile,
  Stat,
  Status,
  Table,
} from "./components";
import { api, useDemo, type DemoHealth } from "./demo";

const roles: Role[] = ["PATIENT", "DOCTOR", "NURSE", "MIDWIFE", "ADMIN"];

export function Admin({ screen }: { screen: string; record?: string | undefined }) {
  if (screen === "users") return <Users />;
  if (screen === "audit") return <AuditLog />;
  return <Health />;
}

function Health() {
  const { data } = useDemo();
  const [lastChecked, setLastChecked] = useState("");
  const [health, setHealth] = useState<DemoHealth>();
  const [error, setError] = useState("");
  async function check() {
    try {
      setHealth(await api<DemoHealth>("/admin/health"));
      setLastChecked(date(new Date().toISOString(), "HH:mm:ss"));
      setError("");
    } catch (error) {
      setError(error instanceof Error ? error.message : "Health check unavailable.");
    }
  }
  useEffect(() => {
    void check();
  }, []);
  const serviceHealth = health
    ? [
        ["API gateway", "HTTP routing and availability", health.api, "—"],
        ["Identity & access", "Sessions and role lookups", health.iam, "—"],
        ["Clinical & FHIR", "Maternal and patient resources", health.clinical, "—"],
        ["Care operations", "CHDR and appointment workflows", health.operations, "—"],
        [
          "Kafka event delivery",
          "Clinical outbox and event consumers",
          health.deadLetters ? "Degraded" : health.kafka,
          `${health.pendingEvents} pending · ${health.processedEvents} processed · ${health.deadLetters} failed`,
        ],
      ]
    : [];
  return (
    <>
      <Heading
        title="Platform overview"
        subtitle="Live service and Kafka event health for the synthetic demo."
        action={
          <button className="button secondary" onClick={() => void check()}>
            <ArrowClockwiseIcon />
            Refresh health
          </button>
        }
      />
      <div className="metric-grid four">
        <Stat
          label="Active accounts"
          value={data.users.filter((user) => user.status === "ACTIVE").length}
          detail="Across all demo roles"
          icon={UsersIcon}
          href="/admin/users"
        />
        <Stat
          label="Suspended accounts"
          value={data.users.filter((user) => user.status === "SUSPENDED").length}
          detail="Account access paused"
          icon={UserMinusIcon}
          tone="amber"
          href="/admin/users"
        />
        <Stat
          label="Connected clinics"
          value={data.clinical.clinics.length}
          detail="Clinic assignments available"
          icon={HeartbeatIcon}
          tone="mint"
        />
        <Stat
          label="Denied events"
          value={data.audit.filter((row) => row.outcome === "DENIED").length}
          detail="In the read-only audit log"
          icon={ShieldCheckIcon}
          tone="lilac"
          href="/admin/audit"
        />
      </div>
      <Card
        title="Service health"
        subtitle={lastChecked ? `Last checked at ${lastChecked}` : "Current service status"}
        action={<IconTile icon={ActivityIcon} tone="mint" />}
      >
        {error && (
          <p className="form-error" role="alert">
            {error}
          </p>
        )}
        <Table
          header={["Service", "Scope", "Status", "Queue"]}
          rows={serviceHealth.map(([name, scope, status, measure]) => [
            name,
            <strong key="service">{name}</strong>,
            scope,
            <Status key="s" value={status ?? "Unknown"} />,
            measure,
          ])}
          empty={error ? "Health status is unavailable." : "Checking service health…"}
        />
      </Card>
      <Card
        title="Recent audit activity"
        action={
          <Link className="text-link" href="/admin/audit">
            <ClipboardTextIcon />
            View audit log
          </Link>
        }
      >
        <Table
          header={["Time", "Actor", "Action", "Outcome"]}
          rows={data.audit
            .slice(0, 4)
            .map((row, index) => [
              `${row.at}-${index}`,
              date(row.at, "d MMM, HH:mm"),
              row.actor,
              row.action,
              <Status key="s" value={row.outcome} />,
            ])}
        />
      </Card>
    </>
  );
}

function Users() {
  const { data, mutate } = useDemo();
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [query, setQuery] = useState("");
  const [roleFilter, setRoleFilter] = useState("all");
  const [statusFilter, setStatusFilter] = useState("all");
  const [editing, setEditing] = useState<User | "new">();
  const [confirm, setConfirm] = useState<User>();
  const visible = data.users.filter(
    (user) =>
      (roleFilter === "all" || user.role === roleFilter) &&
      (statusFilter === "all" || user.status === statusFilter) &&
      `${user.name} ${user.email} ${user.clinic}`
        .toLowerCase()
        .includes(query.trim().toLowerCase()),
  );
  async function toggle() {
    if (!confirm) return;
    setBusy(true);
    setError("");
    try {
      await mutate(`/admin/users/${confirm.id}`, "PATCH", { enabled: confirm.status !== "ACTIVE" });
      setConfirm(undefined);
    } catch (error) {
      setError(error instanceof Error ? error.message : "Could not change the account status.");
    } finally {
      setBusy(false);
    }
  }
  return (
    <>
      <Heading
        title="Users & roles"
        subtitle="Manage demo accounts, access roles and clinic assignments."
        action={
          <button className="button primary" onClick={() => setEditing("new")}>
            <PlusIcon />
            Create user
          </button>
        }
      />
      <Card>
        <div className="filter-bar">
          <label className="search">
            <MagnifyingGlassIcon />
            <input
              aria-label="Search users"
              placeholder="Search name, email or clinic"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
          </label>
          <label className="inline-field">
            Role
            <select value={roleFilter} onChange={(e) => setRoleFilter(e.target.value)}>
              <option value="all">All roles</option>
              {roles.map((role) => (
                <option key={role}>{role}</option>
              ))}
            </select>
          </label>
          <label className="inline-field">
            Status
            <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
              <option value="all">All statuses</option>
              <option>ACTIVE</option>
              <option>SUSPENDED</option>
            </select>
          </label>
        </div>
        <Table
          header={["Account", "Role", "Clinic", "Last sign-in", "Status", "Actions"]}
          rows={visible.map((user) => [
            user.id,
            <div key="account" className="cell-primary">
              <strong>{user.name}</strong>
              <small>{user.email}</small>
            </div>,
            user.role,
            user.clinic,
            user.lastLogin ? date(user.lastLogin, "d MMM, HH:mm") : "—",
            <Status key="s" value={user.status} />,
            <div className="row-actions" key="actions">
              <button
                className="icon-button"
                aria-label={`Edit ${user.name}`}
                onClick={() => setEditing(user)}
              >
                <PencilSimpleIcon />
              </button>
              <button
                className="button subtle"
                onClick={() => {
                  setError("");
                  setConfirm(user);
                }}
              >
                {user.status === "ACTIVE" ? "Suspend" : "Reactivate"}
              </button>
            </div>,
          ])}
          empty="No accounts match these filters."
        />
      </Card>
      {editing && (
        <UserForm
          user={editing === "new" ? undefined : editing}
          onClose={() => setEditing(undefined)}
        />
      )}
      {confirm && (
        <Drawer
          title={confirm.status === "ACTIVE" ? "Suspend account" : "Reactivate account"}
          description={confirm.name}
          onClose={() => setConfirm(undefined)}
        >
          <p>
            {confirm.status === "ACTIVE"
              ? "This moves the demo account to Suspended and records the change in the audit log."
              : "This restores the demo account to Active and records the change in the audit log."}
          </p>
          {error && (
            <p role="alert" className="form-error">
              {error}
            </p>
          )}
          <div className="form-actions">
            <button className="button secondary" onClick={() => setConfirm(undefined)}>
              Cancel
            </button>
            <button className="button primary" disabled={busy} onClick={() => void toggle()}>
              {confirm.status === "ACTIVE" ? "Suspend account" : "Reactivate account"}
            </button>
          </div>
        </Drawer>
      )}
    </>
  );
}

function UserForm({ user, onClose }: { user?: User | undefined; onClose: () => void }) {
  const { data, mutate } = useDemo();
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const clinicOptions = [
    ...new Set([
      ...data.clinical.clinics.map((clinic) => clinic.name),
      ...(user?.clinic ? [user.clinic] : []),
    ]),
  ];
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    const name = String(form.get("name") ?? "").trim();
    const email = String(form.get("email") ?? "")
      .trim()
      .toLowerCase();
    if (
      !name ||
      data.users.some((entry) => entry.id !== user?.id && entry.email.toLowerCase() === email)
    ) {
      setError(!name ? "Enter a name for the user." : "An account with this email already exists.");
      return;
    }
    const entry = {
      name,
      email,
      role: String(form.get("role")) as Role,
      clinic: String(form.get("clinic")),
    };
    setBusy(true);
    setError("");
    try {
      await mutate(
        user ? `/admin/users/${user.id}` : "/admin/users",
        user ? "PATCH" : "POST",
        entry,
      );
      onClose();
    } catch (error) {
      setError(error instanceof Error ? error.message : "Could not save the account.");
    } finally {
      setBusy(false);
    }
  }
  return (
    <Drawer
      title={user ? "Edit user" : "Create user"}
      description="Demo account and access settings"
      onClose={onClose}
    >
      <form className="app-form" onSubmit={submit}>
        <label>
          Full name
          <input name="name" defaultValue={user?.name} required />
        </label>
        <label>
          Demo email
          <input
            type="email"
            name="email"
            defaultValue={user?.email}
            placeholder="user@example.test"
            required
          />
        </label>
        <label>
          Role
          <select aria-label="Role" name="role" defaultValue={user?.role ?? "PATIENT"}>
            {roles.map((role) => (
              <option key={role}>{role}</option>
            ))}
          </select>
        </label>
        <label>
          Assigned clinic
          <select
            aria-label="Assigned clinic"
            name="clinic"
            defaultValue={user?.clinic ?? "Unassigned"}
          >
            <option>Unassigned</option>
            {clinicOptions
              .filter((name) => name !== "Unassigned")
              .map((name) => (
                <option key={name}>{name}</option>
              ))}
          </select>
        </label>
        {error && (
          <p className="form-error" role="alert">
            {error}
          </p>
        )}
        <div className="form-actions">
          <button className="button secondary" type="button" onClick={onClose}>
            Cancel
          </button>
          <button className="button primary" type="submit" disabled={busy}>
            <UserPlusIcon />
            {user ? "Save changes" : "Create user"}
          </button>
        </div>
      </form>
    </Drawer>
  );
}

function AuditLog() {
  const { data } = useDemo();
  const [query, setQuery] = useState("");
  const [outcome, setOutcome] = useState("all");
  const [role, setRole] = useState("all");
  const [preview, setPreview] = useState(false);
  const filtered = data.audit.filter(
    (item) =>
      (outcome === "all" || item.outcome === outcome) &&
      (role === "all" || item.role === role) &&
      `${item.actor} ${item.resource} ${item.action}`
        .toLowerCase()
        .includes(query.trim().toLowerCase()),
  );
  const exportCsv = csv([
    ["Timestamp", "Actor", "Role", "Action", "Resource", "Outcome"],
    ...filtered.map((item) => [
      item.at,
      item.actor,
      item.role,
      item.action,
      item.resource,
      item.outcome,
    ]),
  ]);
  return (
    <>
      <Heading
        title="Audit log"
        subtitle="Read-only access to demo clinical and administrative events."
        action={
          <button className="button primary" onClick={() => setPreview(true)}>
            <DownloadSimpleIcon />
            Export preview
          </button>
        }
      />
      <Card>
        <div className="filter-bar">
          <label className="search">
            <MagnifyingGlassIcon />
            <input
              aria-label="Search audit log"
              placeholder="Search actor, resource or action"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
          </label>
          <label className="inline-field">
            Role
            <select value={role} onChange={(e) => setRole(e.target.value)}>
              <option value="all">All roles</option>
              {[...roles, "SYSTEM"].map((item) => (
                <option key={item}>{item}</option>
              ))}
            </select>
          </label>
          <label className="inline-field">
            Outcome
            <select value={outcome} onChange={(e) => setOutcome(e.target.value)}>
              <option value="all">All outcomes</option>
              <option>SUCCESS</option>
              <option>DENIED</option>
            </select>
          </label>
        </div>
        <Table
          header={["Timestamp", "Actor", "Role", "Action", "Resource", "Outcome"]}
          rows={filtered.map((item, index) => [
            `${item.at}-${index}`,
            date(item.at, "d MMM yyyy, HH:mm"),
            item.actor,
            item.role,
            item.action,
            item.resource,
            <Status key="s" value={item.outcome} />,
          ])}
          empty="No audit events match these filters."
        />
      </Card>
      {preview && (
        <Drawer
          title="Audit export preview"
          description={`${filtered.length} events match the current filters.`}
          onClose={() => setPreview(false)}
        >
          <pre className="code-preview">{exportCsv}</pre>
          <button
            className="button primary"
            disabled={!filtered.length}
            onClick={() => downloadText("adhya-demo-audit.csv", exportCsv, "text/csv")}
          >
            <DownloadSimpleIcon />
            Download CSV
          </button>
        </Drawer>
      )}
    </>
  );
}
