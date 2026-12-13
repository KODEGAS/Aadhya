"use client";

import Image from "next/image";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import {
  ActivityIcon,
  BabyIcon,
  BellIcon,
  CalendarDotsIcon,
  CaretDownIcon,
  CaretRightIcon,
  ChartBarIcon,
  CheckIcon,
  ClipboardTextIcon,
  FirstAidKitIcon,
  GearSixIcon,
  HeartbeatIcon,
  HouseIcon,
  ListIcon,
  PillIcon,
  ShieldCheckIcon,
  SparkleIcon,
  StethoscopeIcon,
  UserPlusIcon,
  UsersIcon,
  WarningCircleIcon,
  XIcon,
  BuildingsIcon,
  type Icon,
} from "@phosphor-icons/react";
import { Card, Drawer, Empty, ScreenState, Status, ViewBoundary } from "./components";
import { useDemo, type ViewState } from "./demo";
import { portals, portalKeys, portalHref, type Portal } from "./navigation";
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

const roleIcons = {
  mother: BabyIcon,
  clinical: StethoscopeIcon,
  midwife: FirstAidKitIcon,
  admin: ShieldCheckIcon,
};
const stateLabels: Record<ViewState, string> = {
  ready: "Ready",
  loading: "Loading",
  empty: "Empty",
  error: "Error",
};

export function Adhya({ path }: { path: string[] }) {
  const [rawRole = "mother", screen = "overview", record] = path;
  const role = rawRole as Portal;
  const portal = portals[role];
  const page = (portal.pages as Record<string, string>)[screen];
  const [menu, openMenu] = useState(false);
  const [notifications, showNotifications] = useState(false);
  const roleMenu = useRef<HTMLDetailsElement>(null);
  const settings = useRef<HTMLDetailsElement>(null);
  const menuToggle = useRef<HTMLButtonElement>(null);
  const menuClose = useRef<HTMLButtonElement>(null);
  const {
    data,
    state,
    setState,
    identity,
    portal: currentPortal,
    initialize,
    switchPortal,
    busy,
    fault,
  } = useDemo();
  const router = useRouter();
  const defaultMother = path.length === 0;
  const inScope = currentPortal === role;
  const unread = inScope ? data.alerts.filter((alert) => !alert.acknowledged) : [];
  const View = { mother: Mother, clinical: Clinical, midwife: Midwife, admin: Admin }[role];

  useEffect(() => {
    void initialize(defaultMother);
  }, [defaultMother, initialize]);

  async function choosePortal(key: Portal) {
    if (roleMenu.current) roleMenu.current.open = false;
    if (await switchPortal(key)) router.push(portalHref(key));
  }

  useEffect(() => {
    const closePopover = (event: PointerEvent) => {
      if (!(event.target instanceof Node)) return;
      for (const item of [roleMenu.current, settings.current]) {
        if (item?.open && !item.contains(event.target)) item.open = false;
      }
    };
    const escape = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      for (const item of [roleMenu.current, settings.current]) {
        if (item?.open) {
          item.open = false;
          item.querySelector("summary")?.focus();
        }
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
                  onClick={() => {
                    openMenu(false);
                    setState("ready");
                  }}
                  aria-current={key === screen ? "page" : undefined}
                >
                  <Icon size={22} weight={key === screen ? "duotone" : "regular"} />
                  {label}
                </Link>
              );
            })}
          </nav>
        </div>
        <div className="sidebar-foot">
          <details ref={settings} className="popover preview-menu">
            <summary>
              <GearSixIcon size={21} />
              Preview states
              <CaretDownIcon size={14} />
            </summary>
            <div className="popover-box">
              {Object.entries(stateLabels).map(([key, label]) => (
                <button
                  key={key}
                  onClick={() => {
                    setState(key as ViewState);
                    if (settings.current) settings.current.open = false;
                    openMenu(false);
                  }}
                >
                  {label}
                  {state === key && <CheckIcon />}
                </button>
              ))}
            </div>
          </details>
          <div className="demo-tag">
            <SparkleIcon size={19} weight="duotone" />
            <span>
              Demo workspace<small>Synthetic data</small>
            </span>
          </div>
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
            <details className="popover role-switch" ref={roleMenu}>
              <summary aria-label="Switch portal">
                <span className="role-dot" />
                <span>{portal.short}</span>
                <CaretDownIcon size={14} />
              </summary>
              <div className="popover-box">
                {portalKeys.map((key) => {
                  const Icon = roleIcons[key];
                  return (
                    <Link
                      href={portalHref(key)}
                      key={key}
                      onClick={(event) => {
                        event.preventDefault();
                        void choosePortal(key);
                      }}
                    >
                      <Icon size={21} weight="duotone" />
                      <span>{portals[key].label}</span>
                      {key === role && <CheckIcon />}
                    </Link>
                  );
                })}
              </div>
            </details>
            <button
              className="icon-button notification-button"
              aria-label="Notifications"
              onClick={() => showNotifications(true)}
            >
              <BellIcon size={21} />
              {unread.length > 0 && <span />}
            </button>
            <div className="profile">
              <Avatar role={role} />
              <div>
                <strong>{inScope ? (identity?.name ?? portal.person) : portal.person}</strong>
                <small>{portal.role}</small>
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
                title="The demo workspace is unavailable"
                detail={fault}
                action={
                  <button className="button primary" onClick={() => void initialize(defaultMother)}>
                    Retry
                  </button>
                }
              />
            </Card>
          ) : !inScope ? (
            <Card>
              <Empty
                title={portal.label}
                detail="Open this workspace as a synthetic demo account."
                action={
                  <button className="button primary" onClick={() => void choosePortal(role)}>
                    Open {portal.label.toLowerCase()}
                  </button>
                }
              />
            </Card>
          ) : (
            <ViewBoundary>
              <View screen={screen} record={record} />
            </ViewBoundary>
          )}
        </main>
      </div>
      {notifications && (
        <Drawer
          title="Notifications"
          description="Unread items in this demo workspace."
          onClose={() => showNotifications(false)}
        >
          {unread.length === 0 ? (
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
