"use client";

import Image from "next/image";
import Link from "next/link";
import { useEffect, useRef, type ReactNode } from "react";
import {
  ArrowLeftIcon,
  ArrowRightIcon,
  ArrowClockwiseIcon,
  CircleNotchIcon,
  WarningCircleIcon,
  XIcon,
  type Icon,
} from "@phosphor-icons/react";
import { format, parseISO } from "date-fns";
import { useDemo, type ViewState } from "./demo";

export const date = (value: string, pattern = "d MMM yyyy") => {
  const parsed = parseISO(value.replace(" ", "T"));
  return Number.isNaN(parsed.getTime()) ? value : format(parsed, pattern);
};

export function Status({ value, tone }: { value: string; tone?: string | undefined }) {
  const key = value.toLowerCase().replaceAll("_", " ");
  const resolvedTone =
    tone ??
    ([
      "low",
      "normal",
      "given",
      "completed",
      "success",
      "healthy",
      "active",
      "online",
      "verified",
      "resolved",
    ].includes(key)
      ? "green"
      : ["overdue", "missed", "high", "high risk", "critical", "denied", "unavailable"].includes(
            key,
          )
        ? "red"
        : ["moderate", "monitoring", "warning", "suspended", "degraded", "pending", "due"].includes(
              key,
            )
          ? "amber"
          : "pink");
  const labels: Record<string, string> = {
    low: "Normal",
    moderate: "Monitoring",
    high: "High risk",
  };
  return (
    <span className={`status status-${resolvedTone}`}>
      <span aria-hidden="true" />
      {labels[key] ?? key.charAt(0).toUpperCase() + key.slice(1)}
    </span>
  );
}

export function IconTile({ icon: Icon, tone = "pink" }: { icon: Icon; tone?: string | undefined }) {
  return (
    <span className={`icon-tile tile-${tone}`}>
      <Icon size={24} weight="duotone" aria-hidden="true" />
    </span>
  );
}

export function Heading({
  title,
  subtitle,
  action,
  back,
}: {
  title: string;
  subtitle?: ReactNode;
  action?: ReactNode;
  back?: { href: string; label: string };
}) {
  return (
    <header className="page-heading">
      <div>
        {back && (
          <Link href={back.href} className="text-link back-link">
            <ArrowLeftIcon />
            {back.label}
          </Link>
        )}
        <h1>{title}</h1>
        {subtitle && <p>{subtitle}</p>}
      </div>
      {action && <div className="heading-action">{action}</div>}
    </header>
  );
}

export function Card({
  title,
  subtitle,
  action,
  className = "",
  children,
}: {
  title?: string;
  subtitle?: ReactNode;
  action?: ReactNode;
  className?: string;
  children?: ReactNode;
}) {
  return (
    <section className={`panel ${className}`}>
      {(title || subtitle || action) && (
        <header className="panel-header">
          <div>
            {title && <h2>{title}</h2>}
            {subtitle && <p>{subtitle}</p>}
          </div>
          {action}
        </header>
      )}
      {children}
    </section>
  );
}

export function Stat({
  label,
  value,
  detail,
  icon,
  tone,
  href,
}: {
  label: string;
  value: ReactNode;
  detail: ReactNode;
  icon: Icon;
  tone?: string;
  href?: string;
}) {
  const body = (
    <>
      <div className="stat-header">
        <IconTile icon={icon} tone={tone} />
        {href && <ArrowRightIcon className="stat-arrow" aria-hidden />}
      </div>
      <div>
        <p className="stat-label">{label}</p>
        <div className="stat-value">{value}</div>
        <p className="stat-detail">{detail}</p>
      </div>
    </>
  );
  return href ? (
    <Link href={href} className="panel stat stat-link">
      {body}
    </Link>
  ) : (
    <div className="panel stat">{body}</div>
  );
}

export function Tabs<T extends string>({
  values,
  active,
  onChange,
}: {
  values: readonly (readonly [T, string])[];
  active: T;
  onChange: (tab: T) => void;
}) {
  return (
    <div className="tabs" role="group" aria-label="View options">
      {values.map(([key, label]) => (
        <button key={key} type="button" aria-pressed={key === active} onClick={() => onChange(key)}>
          {label}
        </button>
      ))}
    </div>
  );
}

export function Table({
  header,
  rows,
  empty = "No matching records.",
}: {
  header: string[];
  rows: ReactNode[][];
  empty?: string;
}) {
  if (rows.length === 0) return <Empty title={empty} />;
  return (
    <div className="table-wrap" role="region" aria-label="Records table" tabIndex={0}>
      <table role="table">
        <thead role="rowgroup">
          <tr role="row">
            {header.map((text) => (
              <th role="columnheader" key={text} scope="col">
                {text}
              </th>
            ))}
          </tr>
        </thead>
        <tbody role="rowgroup">
          {rows.map(([key, ...cells]) => (
            <tr role="row" key={String(key)}>
              {cells.map((cell, index) => (
                <td role="cell" key={index}>
                  <span className="mobile-field" aria-hidden="true">
                    {header[index]}
                  </span>
                  <div>{cell}</div>
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

export function Empty({
  title,
  detail,
  action,
}: {
  title: string;
  detail?: string;
  action?: ReactNode;
}) {
  return (
    <div className="empty-state">
      <Image src="/assets/empty-record.webp" alt="" width={144} height={120} />
      <h2>{title}</h2>
      {detail && <p>{detail}</p>}
      {action}
    </div>
  );
}

export function ViewBoundary({ children }: { children: ReactNode }) {
  const { state, setState } = useDemo();
  if (state === "ready") return children;
  return <ScreenState state={state} onRetry={() => setState("ready")} />;
}

export function ScreenState({
  state,
  onRetry,
}: {
  state: Exclude<ViewState, "ready">;
  onRetry?: () => void;
}) {
  if (state === "loading")
    return (
      <section className="panel state-panel" role="status">
        <div className="loading-label">
          <CircleNotchIcon className="spin" />
          Loading preview
        </div>
        <div className="skeleton" />
        <div className="skeleton short" />
        <div className="skeleton" />
      </section>
    );
  if (state === "empty")
    return (
      <section className="panel state-panel">
        <Empty
          title="No records to display"
          detail="Use the demo records to explore this view."
          action={
            <button className="button primary" onClick={onRetry}>
              Restore demo records
            </button>
          }
        />
      </section>
    );
  return (
    <section className="panel state-panel">
      <div className="empty-state" role="alert">
        <IconTile icon={WarningCircleIcon} tone="amber" />
        <h2>We couldn’t load this view</h2>
        <p>The preview data is temporarily unavailable.</p>
        <button className="button primary" onClick={onRetry}>
          <ArrowClockwiseIcon />
          Retry
        </button>
      </div>
    </section>
  );
}

export function Drawer({
  title,
  description,
  children,
  onClose,
}: {
  title: string;
  description?: string;
  children: ReactNode;
  onClose: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const element = dialog.current;
    const trigger = document.activeElement;
    if (element && !element.open) element.showModal();
    return () => {
      if (element?.open) element.close();
      if (trigger instanceof HTMLElement && trigger.isConnected) trigger.focus();
    };
  }, []);
  return (
    <dialog
      ref={dialog}
      className="drawer"
      aria-label={title}
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
      onClick={(event) => {
        if (event.target === event.currentTarget) {
          const rect = event.currentTarget.getBoundingClientRect();
          if (event.clientX < rect.left) onClose();
        }
      }}
    >
      <header className="drawer-header">
        <div>
          <h2>{title}</h2>
          {description && <p>{description}</p>}
        </div>
        <button className="icon-button" aria-label="Close dialog" onClick={onClose}>
          <XIcon />
        </button>
      </header>
      <div className="drawer-body">{children}</div>
    </dialog>
  );
}

export function downloadText(filename: string, text: string, type: string) {
  const url = URL.createObjectURL(new Blob([text], { type }));
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = filename;
  anchor.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export function csv(rows: readonly (readonly (string | number)[])[]) {
  return rows
    .map((row) => row.map((value) => `"${String(value).replaceAll('"', '""')}"`).join(","))
    .join("\n");
}
