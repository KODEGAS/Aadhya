"use client";

import Image from "next/image";
import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import {
  ActivityIcon,
  BabyIcon,
  BellIcon,
  CalendarDotsIcon,
  CaretDownIcon,
  CaretRightIcon,
  ChartBarIcon,
  ClipboardTextIcon,
  HeartbeatIcon,
  HouseIcon,
  ListIcon,
  PillIcon,
  SignOutIcon,
  UserPlusIcon,
  UsersIcon,
  WarningCircleIcon,
  XIcon,
  BuildingsIcon,
  type Icon,
} from "@phosphor-icons/react";
import { Card, date, Drawer, Empty, ScreenState, Status } from "./components";
import { childReminders } from "./child-records";
import { api, useWorkspace, WorkspaceApiError } from "./workspace";
import { portals, portalHref, type Portal } from "./navigation";
import { Mother } from "./mother";
import { Clinical } from "./clinical";
import { Midwife } from "./midwife";
import { Admin } from "./admin";

const icons: Record<string, Icon> = {
  overview: HouseIcon,
  pregnancy: HeartbeatIcon,
  appointments: CalendarDotsIcon,
  medicines: PillIcon,
  child: BabyIcon,
  patients: UsersIcon,
  pregnancies: HeartbeatIcon,
  alerts: WarningCircleIcon,
  clinics: BuildingsIcon,
  reports: ChartBarIcon,
  children: BabyIcon,
  register: UserPlusIcon,
  reminders: BellIcon,
  users: UsersIcon,
  audit: ClipboardTextIcon,
};

export function Adhya({
  portal: role,
  screen,
  record,
}: {
  portal: Portal;
  screen: string;
  record?: string | undefined;
}) {
  const portal = portals[role];
  const page = (portal.pages as Record<string, string>)[screen];
  const [menu, openMenu] = useState(false);
  const [notifications, showNotifications] = useState(false);
  const accountMenu = useRef<HTMLDetailsElement>(null);
  const menuToggle = useRef<HTMLButtonElement>(null);
  const menuClose = useRef<HTMLButtonElement>(null);
  const { data, identity, refresh, busy, fault } = useWorkspace();
  const [logoutError, setLogoutError] = useState("");
  const [signingOut, setSigningOut] = useState(false);
  const unread = data.alerts.filter((alert) => !alert.acknowledged);
  const reminders = childReminders(data.chdr).filter((item) =>
    item.recipients.includes(role === "mother" ? "MOTHER" : "PHM"),
  );
  const View = { mother: Mother, clinical: Clinical, midwife: Midwife, admin: Admin }[role];

  async function signOut() {
    setSigningOut(true);
    setLogoutError("");
    try {
      await api("/auth/logout", "POST");
      window.location.replace("/login");
    } catch (error) {
      if (error instanceof WorkspaceApiError && error.status === 401)
        window.location.replace("/login");
      else {
        setLogoutError("Could not sign out. Try again.");
        setSigningOut(false);
      }
    }
  }

  useEffect(() => {
    const closePopover = (event: PointerEvent) => {
      if (!(event.target instanceof Node)) return;
      const item = accountMenu.current;
      if (item?.open && !item.contains(event.target)) item.open = false;
    };
    const escape = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      const item = accountMenu.current;
      if (item?.open) {
        item.open = false;
        item.querySelector("summary")?.focus();
      }
      if (menu) {
        openMenu(false);
        menuToggle.current?.focus();
      }
    };
    document.addEventListener("pointerdown", closePopover);
    document.addEventListener("keydown", escape);
    if (menu) menuClose.current?.focus();
    return () => {
      document.removeEventListener("pointerdown", closePopover);
      document.removeEventListener("keydown", escape);
    };
  }, [menu]);

  return (
    <div className="app-shell">
      {menu && (
        <button
          className="mobile-scrim"
          aria-label="Close navigation"
          onClick={() => openMenu(false)}
        />
      )}
      <aside id="portal-navigation" className={`sidebar ${menu ? "sidebar-open" : ""}`}>
        <Link
          className="brand"
          href={portalHref(role)}
          onClick={() => openMenu(false)}
          aria-label="Adhya portal home"
        >
          <Image
            className="brand-logo"
            src="/assets/aadhya-logo.webp"
            width={86}
            height={109}
            alt=""
            priority
          />
          <small>Maternal & child health</small>
        </Link>
        <button
          ref={menuClose}
          className="icon-button mobile-close"
          onClick={() => {
            openMenu(false);
            menuToggle.current?.focus();
          }}
          aria-label="Close navigation"
        >
          <XIcon />
        </button>
        <div className="sidebar-body">
          <p className="nav-label">{portal.short} workspace</p>
          <nav aria-label={portal.label}>
            {Object.entries(portal.pages).map(([key, label]) => {
              const Icon = icons[key] ?? ActivityIcon;
              return (
                <Link
                  href={portalHref(role, key)}
                  key={key}
                  onClick={() => openMenu(false)}
                  aria-current={key === screen ? "page" : undefined}
                >
                  <Icon size={22} weight={key === screen ? "duotone" : "regular"} />
                  {label}
                </Link>
              );
            })}
          </nav>
        </div>
      </aside>
      <div className="workspace">
        <header className="topbar">
          <div className="crumbs">
            <button
              ref={menuToggle}
              className="icon-button mobile-toggle"
              onClick={() => openMenu(true)}
              aria-label="Open navigation"
              aria-expanded={menu}
              aria-controls="portal-navigation"
            >
              <ListIcon />
            </button>
            <Image
              className="mobile-brand"
              src="/assets/aadhya-mark.png"
              width={27}
              height={27}
              alt=""
            />
            <span>{portal.label}</span>
            <CaretRightIcon size={14} />
            <strong>{page}</strong>
          </div>
          <div className="top-actions">
            <details className="popover role-switch" ref={accountMenu}>
              <summary aria-label="Account menu">
                <span className="role-dot" />
                <span>{portal.short}</span>
                <CaretDownIcon size={14} />
              </summary>
              <div className="popover-box">
                {identity.preview ? (
                  <p className="preview-account-note">Local workspace · Sample records</p>
                ) : (
                  <Link href="/account/password">Change password</Link>
                )}
                <button type="button" onClick={() => void signOut()} disabled={signingOut}>
                  Sign out <SignOutIcon size={18} />
                </button>
                {logoutError && (
                  <p className="form-error" role="alert">
                    {logoutError}
                  </p>
                )}
              </div>
            </details>
            <button
              className="icon-button notification-button"
              aria-label="Notifications"
              onClick={() => {
                showNotifications(true);
                void refresh().catch(() => {});
              }}
            >
              <BellIcon size={21} />
              {(unread.length > 0 || reminders.length > 0) && <span />}
            </button>
            <div className="profile">
              <Avatar role={role} />
              <div>
                <strong>{identity.name}</strong>
                <small>{identity.preview ? "Local preview" : portal.role}</small>
              </div>
            </div>
          </div>
        </header>
        <main className="content" id="main-content">
          {busy ? (
            <ScreenState state="loading" />
          ) : fault ? (
            <Card>
              <Empty
                title="The workspace is unavailable"
                detail={fault}
                action={
                  <button className="button primary" onClick={() => void refresh().catch(() => {})}>
                    Retry
                  </button>
                }
              />
            </Card>
          ) : (
            <View screen={screen} record={record} />
          )}
        </main>
      </div>
      {notifications && (
        <Drawer
          title="Notifications"
          description="Unread items in your workspace."
          onClose={() => showNotifications(false)}
        >
          {unread.length === 0 && reminders.length === 0 ? (
            <p className="muted">You’re all caught up.</p>
          ) : (
            unread.map((alert) => (
              <Card
                key={alert.id}
                title={alert.title}
                subtitle={alert.detail}
                action={<Status value={alert.severity} />}
              />
            ))
          )}
          {reminders.map((item) => (
            <Card
              key={item.key}
              title={item.detail}
              subtitle={`${item.childName} · ${date(item.date)}`}
              action={<Status value={item.severity} />}
            />
          ))}
          {role === "mother" && (
            <Link
              href="/mother/appointments"
              className="button secondary"
              onClick={() => showNotifications(false)}
            >
              View appointments
            </Link>
          )}
          {role === "clinical" && (
            <Link
              href="/clinical/alerts"
              className="button secondary"
              onClick={() => showNotifications(false)}
            >
              Open triage
            </Link>
          )}
        </Drawer>
      )}
    </div>
  );
}

export function Avatar({ role }: { role: Portal }) {
  return <span className={`avatar avatar-${role}`} aria-hidden="true" />;
}
