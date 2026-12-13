"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import {
  ActivityIcon,
  ArrowRightIcon,
  BabyIcon,
  BellRingingIcon,
  CheckIcon,
  ClipboardTextIcon,
  ClockCounterClockwiseIcon,
  MagnifyingGlassIcon,
  PencilSimpleIcon,
  PlusIcon,
  UserPlusIcon,
} from "@phosphor-icons/react";
import {
  deriveGrowth,
  exactAge,
  growthConcern,
  notifications,
  vaccineRows,
  visitRows,
} from "@/lib/chdr/rules";
import {
  DEMO_MOTHER_ACCOUNT_ID,
  CURRENT_PHM,
  type ChildRec,
  type GrowthRec,
} from "@/lib/chdr/store";
import { DEMO_TODAY } from "@/lib/demo/fixtures";
import {
  Card,
  date,
  Drawer,
  Empty,
  Heading,
  IconTile,
  Stat,
  Status,
  Table,
  Tabs,
} from "./components";
import { WhoChart } from "./charts";
import { ChildEntry, demoDate, entryTitles, type EntrySection } from "./chdr-entry";
import { useChdr } from "./demo";

const ages = (dob: string) => Math.max(0, Math.floor(exactAge(dob, DEMO_TODAY).totalMonths));

export function Midwife({ screen, record }: { screen: string; record?: string | undefined }) {
  if (screen === "children")
    return record ? <ChildDetail key={record} id={record} /> : <ChildRegistry />;
  if (screen === "register") return <RegisterChild />;
  if (screen === "reminders") return <ReminderView />;
  return <MidwifeWorklist />;
}

function MidwifeWorklist() {
  const { db } = useChdr();
  const flagged = db.children.filter((child) => {
    const last = deriveGrowth(
      child,
      db.growth.filter((item) => item.childId === child.id),
    ).at(-1);
    return last && growthConcern(last);
  });
  const reminders = notifications(db, DEMO_TODAY).filter((item) => item.recipients.includes("PHM"));
  const overdue = db.children.reduce(
    (sum, child) =>
      sum +
      vaccineRows(child, db.vaccines, DEMO_TODAY).filter((item) => item.status === "OVERDUE")
        .length,
    0,
  );
  return (
    <>
      <Heading
        title="Midwife worklist"
        subtitle="Child health records, visits and follow-up tasks for your PHM area."
        action={
          <Link href="/midwife/register" className="button primary">
            <UserPlusIcon />
            Register child
          </Link>
        }
      />
      <div className="metric-grid four">
        <Stat
          label="Registered children"
          value={db.children.length}
          detail="Child health records · 0–60 months"
          icon={BabyIcon}
          href="/midwife/children"
        />
        <Stat
          label="Growth review"
          value={flagged.length}
          detail="Advisory review flags"
          icon={ActivityIcon}
          tone="mint"
        />
        <Stat
          label="Overdue vaccines"
          value={overdue}
          detail="Based on the demo schedule"
          icon={ClipboardTextIcon}
          tone="amber"
        />
        <Stat
          label="Pending reminders"
          value={reminders.length}
          detail="Visits, vaccines and follow-ups"
          icon={BellRingingIcon}
          tone="lilac"
          href="/midwife/reminders"
        />
      </div>
      <div className="notice">
        <ActivityIcon size={20} />
        <span>
          Growth trajectory indicators are advisory review flags. The care team makes diagnoses.
        </span>
      </div>
      <div className="overview-grid balanced">
        <Card
          title="Assigned children"
          action={
            <Link className="text-link" href="/midwife/children">
              Child registry <ArrowRightIcon />
            </Link>
          }
        >
          {db.children.length ? (
            <div className="list-stack">
              {db.children.map((child) => (
                <Link
                  key={child.id}
                  className="list-row text-link"
                  href={`/midwife/children/${child.id}`}
                >
                  <IconTile icon={BabyIcon} />
                  <div>
                    <strong>{child.name}</strong>
                    <p>
                      {child.regNo} · {ages(child.dob)} months
                    </p>
                  </div>
                  <ArrowRightIcon />
                </Link>
              ))}
            </div>
          ) : (
            <Empty title="No children in your worklist" />
          )}
        </Card>
        <Card
          title="Priority follow-ups"
          action={
            <Link className="text-link" href="/midwife/reminders">
              View reminders <ArrowRightIcon />
            </Link>
          }
        >
          {reminders.length ? (
            <div className="list-stack">
              {reminders.slice(0, 4).map((item) => (
                <div className="list-row" key={item.key}>
                  <div>
                    <strong>{item.detail || "Follow-up"}</strong>
                    <p>
                      {item.childName} · {date(item.date)}
                    </p>
                  </div>
                  <Status value={item.severity} />
                </div>
              ))}
            </div>
          ) : (
            <Empty title="No pending follow-ups" />
          )}
        </Card>
      </div>
      <Card
        title="CHDR activity"
        subtitle="Recently created and corrected records in your demo caseload"
      >
        <Table
          header={["Record", "Child", "Action", "Recorded by"]}
          rows={db.audit
            .slice(-4)
            .reverse()
            .map((item) => [
              item.id,
              item.collection,
              db.children.find((child) => child.id === item.childId)?.name ?? "—",
              item.action === "UPDATE" ? "Corrected" : "Created",
              item.by,
            ])}
          empty="No CHDR activity recorded."
        />
      </Card>
    </>
  );
}

function ChildRegistry() {
  const { db, refresh } = useChdr();
  const [query, setQuery] = useState("");
  const [error, setError] = useState("");
  const children = db.children.filter((child) =>
    [child.name, child.regNo, child.motherName, child.phmArea]
      .join(" ")
      .toLowerCase()
      .includes(query.trim().toLowerCase()),
  );
  return (
    <>
      <Heading
        title="Child registry"
        subtitle="Find children by registration number, name, mother or PHM area."
        action={
          <Link className="button primary" href="/midwife/register">
            <PlusIcon />
            Register child
          </Link>
        }
      />
      <Card>
        <div className="filter-bar">
          <label className="search">
            <MagnifyingGlassIcon />
            <input
              aria-label="Search children"
              placeholder="Search child records"
              value={query}
              onChange={(event) => setQuery(event.target.value)}
            />
          </label>
          <span className="result-count">{children.length} records</span>
        </div>
        {!db.children.length ? (
          <Empty
            title="No child records yet"
            action={
              <button
                className="button primary"
                onClick={async () => {
                  try {
                    await refresh();
                    setError("");
                  } catch (error) {
                    setError(
                      error instanceof Error ? error.message : "Could not refresh child records.",
                    );
                  }
                }}
              >
                Refresh records
              </button>
            }
          />
        ) : (
          <Table
            header={["Child", "Registration", "Age", "Mother", "PHM area", "Family link"]}
            rows={children.map((child) => [
              child.id,
              <Link className="text-link" key="name" href={`/midwife/children/${child.id}`}>
                {child.name}
              </Link>,
              child.regNo,
              `${ages(child.dob)} months`,
              child.motherName,
              child.phmArea,
              <Status
                key="link"
                tone={child.motherAccountId ? "green" : "pink"}
                value={child.motherAccountId ? "Linked" : "Unlinked"}
              />,
            ])}
            empty="No children match your search."
          />
        )}
        {error && (
          <p className="form-error" role="alert">
            {error}
          </p>
        )}
      </Card>
    </>
  );
}

function RegisterChild() {
  const { db, create } = useChdr();
  const router = useRouter();
  const [error, setError] = useState("");
  async function register(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const get = (key: string) => String(form.get(key) ?? "").trim();
    const regNo = get("regNo");
    if (db.children.some((child) => child.regNo.toLowerCase() === regNo.toLowerCase())) {
      setError("This registration number is already in use.");
      return;
    }
    if (
      ![
        regNo,
        get("name"),
        get("motherName"),
        get("address"),
        get("birthHospital"),
        get("moh"),
        get("phmArea"),
      ].every(Boolean)
    ) {
      setError("Complete the required registration fields.");
      return;
    }
    const dob = get("dob");
    const regDate = get("regDate");
    if (dob > regDate || regDate > demoDate || exactAge(dob, demoDate).totalMonths >= 61) {
      setError(
        "Choose dates within the 0–60 month demo range. Registration must follow the date of birth.",
      );
      return;
    }
    try {
      const child = await create("children", {
        regNo,
        name: get("name"),
        sex: get("sex") === "M" ? "M" : "F",
        dob,
        regDate,
        motherName: get("motherName"),
        address: get("address"),
        birthHospital: get("birthHospital"),
        moh: get("moh"),
        phmArea: get("phmArea"),
        phmId: CURRENT_PHM.id,
        birthWeightKg: Number(get("weight")),
        birthLengthCm: Number(get("length")),
        bfFirstHour: get("breastfeeding") === "YES" ? "YES" : "NO",
        hypothyroidScreened: get("screened") === "YES" ? "YES" : "NO",
        specialCareReasons: get("special")
          .split("\n")
          .map((line) => line.trim())
          .filter(Boolean),
        ...(get("family") && { motherAccountId: DEMO_MOTHER_ACCOUNT_ID }),
        ...(get("birthRegNo") && { birthRegNo: get("birthRegNo") }),
        ...(get("clinicRegNo") && { clinicRegNo: get("clinicRegNo") }),
        ...(get("result") && { hypothyroidResult: get("result") }),
        ...(get("notes") && { observations: get("notes") }),
      });
      router.push(`/midwife/children/${child.id}`);
    } catch (error) {
      setError(error instanceof Error ? error.message : "Could not save this registration.");
    }
  }
  return (
    <>
      <Heading
        title="Register a child"
        subtitle="Start a synthetic Child Health Development Record."
        back={{ href: "/midwife/children", label: "Child registry" }}
      />
      <Card title="Child & household details">
        <form className="app-form" onSubmit={register}>
          <div className="form-grid">
            <label>
              Child’s full name
              <input name="name" required />
            </label>
            <label>
              Registration number
              <input name="regNo" required placeholder="CHDR-DEMO-002" />
            </label>
            <label>
              Date of birth
              <input type="date" name="dob" max={demoDate} required />
            </label>
            <label>
              Registration date
              <input type="date" name="regDate" defaultValue={demoDate} max={demoDate} required />
            </label>
            <label>
              Sex
              <select name="sex">
                <option value="F">Female</option>
                <option value="M">Male</option>
              </select>
            </label>
            <label>
              Mother’s full name
              <input name="motherName" required />
            </label>
            <label>
              Birth registration number
              <input name="birthRegNo" />
            </label>
            <label>
              Clinic registration number
              <input name="clinicRegNo" />
            </label>
            <label>
              Residential address
              <input name="address" required />
            </label>
            <label>
              Birth hospital
              <input name="birthHospital" required />
            </label>
            <label>
              MOH area
              <input name="moh" required />
            </label>
            <label>
              PHM area
              <input name="phmArea" required />
            </label>
            <label>
              Birth weight (kg)
              <input name="weight" type="number" min="0.1" step="0.01" required />
            </label>
            <label>
              Birth length (cm)
              <input name="length" type="number" min="1" step="0.1" required />
            </label>
            <label>
              Breastfed within first hour
              <select name="breastfeeding">
                <option value="YES">Yes</option>
                <option value="NO">No</option>
              </select>
            </label>
            <label>
              Hypothyroidism screening
              <select name="screened">
                <option value="YES">Screened</option>
                <option value="NO">Not screened</option>
              </select>
            </label>
            <label>
              Screening result
              <input name="result" />
            </label>
            <label className="checkbox">
              <input name="family" type="checkbox" />
              Share with the demo mother account
            </label>
            <label>
              Special care reasons
              <textarea name="special" rows={2} />
            </label>
            <label>
              Birth observations
              <textarea name="notes" rows={2} />
            </label>
          </div>
          {error && (
            <p className="form-error" role="alert">
              {error}
            </p>
          )}
          <div className="form-actions">
            <Link className="button secondary" href="/midwife/children">
              Cancel
            </Link>
            <button type="submit" className="button primary">
              <CheckIcon />
              Save registration
            </button>
          </div>
        </form>
      </Card>
    </>
  );
}

const childTabs = [
  ["growth", "Growth"],
  ["vaccines", "Vaccinations"],
  ["visits", "Home visits"],
  ["feeding", "Feeding"],
  ["supplements", "Supplements"],
  ["screening", "Screening"],
  ["dental", "Dental"],
  ["risks", "Risks"],
  ["special", "Special care"],
  ["reminders", "Reminders"],
] as const;
type ChildTab = (typeof childTabs)[number][0];

function ChildDetail({ id }: { id: string }) {
  const { db } = useChdr();
  const [tab, setTab] = useState<ChildTab>("growth");
  const [drawer, setDrawer] = useState<"history" | "add" | GrowthRec>();
  const child = db.children.find((item) => item.id === id);
  if (!child)
    return (
      <Card>
        <Empty
          title="Child record unavailable"
          action={
            <Link href="/midwife/children" className="button secondary">
              Back to child registry
            </Link>
          }
        />
      </Card>
    );
  const growth = deriveGrowth(
    child,
    db.growth.filter((item) => item.childId === id),
  );
  const audits = [...db.audit].filter((entry) => entry.childId === id).reverse();
  return (
    <>
      <Heading
        title={child.name}
        subtitle={`CHDR ${child.regNo} · Born ${date(child.dob)} · ${ages(child.dob)} months`}
        back={{ href: "/midwife/children", label: "Child registry" }}
        action={
          <button className="button secondary" onClick={() => setDrawer("history")}>
            <ClockCounterClockwiseIcon />
            Audit history
          </button>
        }
      />
      <Card
        className="family-summary"
        title="Child Health Development Record"
        action={<IconTile icon={BabyIcon} />}
      >
        <dl className="facts">
          <div>
            <dt>Mother</dt>
            <dd>{child.motherName}</dd>
          </div>
          <div>
            <dt>Birth weight</dt>
            <dd>{child.birthWeightKg} kg</dd>
          </div>
          <div>
            <dt>PHM area</dt>
            <dd>{child.phmArea}</dd>
          </div>
          <div>
            <dt>Family access</dt>
            <dd>{child.motherAccountId ? "Linked" : "Unlinked"}</dd>
          </div>
        </dl>
      </Card>
      <Card>
        <Tabs values={childTabs} active={tab} onChange={setTab} />
        {tab === "growth" ? (
          <>
            <div className="section-line">
              <div>
                <h2>Weight for age</h2>
                <p>WHO reference chart · 0–60 months</p>
              </div>
              <button className="button primary" onClick={() => setDrawer("add")}>
                <PlusIcon />
                Add measurement
              </button>
            </div>
            <WhoChart
              sex={child.sex}
              measurements={growth.map((entry) => ({
                day: entry.ageDays,
                weight: entry.rec.weightKg,
              }))}
            />
            <p className="notice">
              <ActivityIcon size={19} />
              Growth indicators are advisory review flags. The care team makes diagnoses.
            </p>
            <Table
              header={[
                "Date",
                "Weight",
                "Length / height",
                "Measurement method",
                "Review",
                "Action",
              ]}
              rows={growth.map((entry) => [
                entry.rec.id,
                date(entry.rec.date),
                `${entry.rec.weightKg} kg`,
                entry.rec.heightCm ? `${entry.rec.heightCm} cm` : "—",
                entry.rec.method === "STANDING" ? "Standing" : "Recumbent",
                <Status key="s" value={growthConcern(entry) ? "Monitoring" : "Normal"} />,
                <button className="button subtle" key="b" onClick={() => setDrawer(entry.rec)}>
                  <PencilSimpleIcon />
                  Correct
                </button>,
              ])}
              empty="No growth measurements yet."
            />
          </>
        ) : tab === "reminders" ? (
          <ReminderTable childId={id} />
        ) : (
          <EditableSection section={tab} child={child} key={tab} />
        )}
      </Card>
      {drawer === "history" && (
        <Drawer
          title="Record correction & audit history"
          description="Original values remain in the demo history after a correction."
          onClose={() => setDrawer(undefined)}
        >
          {audits.length ? (
            <div className="list-stack">
              {audits.map((entry) => (
                <div className="list-row" key={entry.id}>
                  <IconTile icon={ClockCounterClockwiseIcon} />
                  <div>
                    <strong>
                      {entry.action === "UPDATE" ? "Corrected" : "Created"} · {entry.collection}
                    </strong>
                    <p>
                      {entry.by} · {date(entry.at, "d MMM yyyy, HH:mm")}
                    </p>
                  </div>
                </div>
              ))}
            </div>
          ) : (
            <Empty title="No audit entries yet" />
          )}
          {growth.flatMap(({ rec }) =>
            (rec.history ?? []).map((version) => (
              <Card
                key={`${rec.id}-${version.at}`}
                title="Previous measurement"
                subtitle={version.reason}
              >
                <pre className="code-preview">{JSON.stringify(version.before, null, 2)}</pre>
              </Card>
            )),
          )}
        </Drawer>
      )}
      {drawer && drawer !== "history" && (
        <MeasurementDrawer
          child={child}
          record={drawer === "add" ? undefined : drawer}
          onClose={() => setDrawer(undefined)}
        />
      )}
    </>
  );
}

function MeasurementDrawer({
  child,
  record,
  onClose,
}: {
  child: ChildRec;
  record?: GrowthRec | undefined;
  onClose: () => void;
}) {
  const { db, create, correctGrowth } = useChdr();
  const [error, setError] = useState("");
  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const measurementDate = String(form.get("date"));
    const reason = String(form.get("reason") ?? "").trim();
    if (
      (record && !reason) ||
      db.growth.some(
        (item) =>
          item.childId === child.id && item.date === measurementDate && item.id !== record?.id,
      )
    ) {
      setError(
        record && !reason
          ? "Enter a reason for this correction."
          : "A measurement already exists for this date.",
      );
      return;
    }
    const height = form.get("height");
    const measurement = {
      date: measurementDate,
      weightKg: Number(form.get("weight")),
      method: form.get("method") === "STANDING" ? ("STANDING" as const) : ("RECUMBENT" as const),
      ...(height ? { heightCm: Number(height) } : {}),
    };
    try {
      if (record)
        await correctGrowth(child.id, record.id, {
          ...measurement,
          reason,
          version: record.version,
        });
      else await create("growth", { ...measurement, childId: child.id });
      onClose();
    } catch {
      setError("Couldn’t save this measurement. Try again.");
    }
  }
  return (
    <Drawer
      title={record ? "Correct growth record" : "Add growth measurement"}
      description={child.name}
      onClose={onClose}
    >
      <form className="app-form" onSubmit={save}>
        <label>
          Date
          <input
            name="date"
            type="date"
            min={child.dob}
            max={demoDate}
            defaultValue={record?.date ?? demoDate}
            required
          />
        </label>
        <label>
          Weight (kg)
          <input
            name="weight"
            type="number"
            min="0.1"
            step="0.01"
            defaultValue={record?.weightKg}
            required
          />
        </label>
        <label>
          Length / height (cm)
          <input
            name="height"
            type="number"
            min="1"
            step="0.1"
            defaultValue={record?.heightCm}
            required={Boolean(record?.heightCm)}
          />
        </label>
        <label>
          Measurement method
          <select name="method" defaultValue={record?.method ?? "STANDING"}>
            <option value="RECUMBENT">Recumbent length</option>
            <option value="STANDING">Standing height</option>
          </select>
        </label>
        {record && (
          <label>
            Reason for correction
            <textarea name="reason" rows={3} required />
          </label>
        )}
        {error && (
          <p className="form-error" role="alert">
            {error}
          </p>
        )}
        <div className="form-actions">
          <button type="button" className="button secondary" onClick={onClose}>
            Cancel
          </button>
          <button className="button primary" type="submit">
            <CheckIcon />
            {record ? "Save correction" : "Save measurement"}
          </button>
        </div>
      </form>
    </Drawer>
  );
}

function EditableSection({ section, child }: { section: EntrySection; child: ChildRec }) {
  const [open, setOpen] = useState(false);
  const title = childTabs.find(([key]) => key === section)?.[1] ?? "CHDR";
  return (
    <>
      <div className="section-line">
        <h2>{title}</h2>
        <button className="button primary" onClick={() => setOpen(true)}>
          <PlusIcon />
          {entryTitles[section]}
        </button>
      </div>
      <ChildSection section={section} child={child} />
      {open && <ChildEntry section={section} child={child} onClose={() => setOpen(false)} />}
    </>
  );
}

function ChildSection({ section, child }: { section: EntrySection; child: ChildRec }) {
  const { db } = useChdr();
  const [filter, setFilter] = useState<"all" | "outstanding">("all");
  const id = child.id;
  if (section === "vaccines")
    return (
      <>
        <Tabs
          values={[
            ["all", "All doses"],
            ["outstanding", "Outstanding"],
          ]}
          active={filter}
          onChange={setFilter}
        />
        <Table
          header={["Vaccine", "Due date", "Given on", "Batch", "Officer", "Status"]}
          rows={vaccineRows(child, db.vaccines, DEMO_TODAY)
            .filter((item) => filter === "all" || ["OVERDUE", "UPCOMING"].includes(item.status))
            .map((item) => [
              item.def.code,
              `${item.def.vaccine} · dose ${item.def.dose}`,
              item.due ? date(item.due) : "—",
              item.given ? date(item.given.date) : "—",
              item.given?.batch ?? "—",
              item.given?.officer ?? "—",
              <Status key="s" value={item.status} />,
            ])}
        />
      </>
    );
  if (section === "visits")
    return (
      <Table
        header={["Visit", "Visit window", "Recorded on", "Observations", "Status"]}
        rows={visitRows(child, db, DEMO_TODAY).map((item) => [
          item.n,
          `Visit ${item.n}`,
          `${date(item.start, "d MMM")} – ${date(item.end)}`,
          item.rec ? date(item.rec.date) : "—",
          item.rec?.recommendations ?? "—",
          <Status key="s" value={item.status} />,
        ])}
      />
    );
  if (section === "feeding")
    return (
      <Table
        header={[
          "Date",
          "Age slot",
          "Exclusive breastfeeding",
          "Complementary feeding",
          "Family food",
          "Remarks",
        ]}
        rows={db.feeding
          .filter((item) => item.childId === id)
          .map((item) => [
            item.id,
            date(item.date),
            item.slot,
            item.ebf ?? "—",
            item.cf ?? "—",
            item.familyFood ?? "—",
            item.remarks ?? "—",
          ])}
      />
    );
  if (section === "supplements")
    return (
      <Table
        header={["Date", "Supplement", "Age slot", "Quantity", "Next due"]}
        rows={db.supplements
          .filter((item) => item.childId === id)
          .map((item) => [
            item.id,
            date(item.date),
            item.type.replaceAll("_", " "),
            `${item.slotMonths} months`,
            item.quantity ?? "—",
            item.nextDue ? date(item.nextDue) : "—",
          ])}
      />
    );
  if (section === "screening")
    return (
      <Table
        header={["Date", "Assessment", "Age slot", "Observer", "Referral", "Status"]}
        rows={db.assessments
          .filter((item) => item.childId === id)
          .map((item) => [
            item.id,
            date(item.date),
            item.kind,
            `${item.slot} months`,
            item.observer,
            item.referral ?? "—",
            <Status key="s" value={item.status} />,
          ])}
      />
    );
  if (section === "dental")
    return (
      <Table
        header={["Date", "Age slot", "Teeth", "Condition", "Observations", "Follow-up"]}
        rows={db.dental
          .filter((item) => item.childId === id)
          .map((item) => [
            item.id,
            date(item.date),
            `${item.slotMonths} months`,
            item.teeth,
            <Status key="s" value={item.condition} />,
            item.observations ?? "—",
            item.followUp ? date(item.followUp) : "—",
          ])}
      />
    );
  if (section === "risks")
    return (
      <Table
        header={["Identified", "Risk", "Action", "Follow-up", "Status"]}
        rows={db.risks
          .filter((item) => item.childId === id)
          .map((item) => [
            item.id,
            date(item.identified),
            item.description,
            item.action ?? "—",
            item.followUp ? date(item.followUp) : "—",
            <Status key="s" value={item.status} />,
          ])}
      />
    );
  return (
    <Table
      header={["Date", "Concern", "Reason", "Action", "Follow-up", "Status"]}
      rows={db.special
        .filter((item) => item.childId === id)
        .map((item) => [
          item.id,
          date(item.date),
          item.concern,
          item.reason ?? "—",
          item.action ?? "—",
          item.followObs ?? "—",
          <Status key="s" value={item.condition} />,
        ])}
    />
  );
}

function ReminderView() {
  return (
    <>
      <Heading
        title="Derived reminders"
        subtitle="Review vaccination, home visit and follow-up reminders for your assigned records."
      />
      <Card>
        <ReminderTable />
      </Card>
    </>
  );
}

function ReminderTable({ childId }: { childId?: string }) {
  const { db, acknowledge } = useChdr();
  const [error, setError] = useState("");
  const rows = notifications(db, DEMO_TODAY).filter(
    (item) => item.recipients.includes("PHM") && (!childId || item.childId === childId),
  );
  return (
    <>
      <Table
        header={["Child", "Reminder", "Due", "Priority", "Action"]}
        rows={rows.map((item) => [
          item.key,
          <Link className="text-link" key="child" href={`/midwife/children/${item.childId}`}>
            {item.childName}
          </Link>,
          item.detail || item.type.replaceAll("_", " "),
          date(item.date),
          <Status key="s" value={item.severity} />,
          <button
            key="ack"
            className="button secondary"
            onClick={async () => {
              try {
                await acknowledge(item.childId, item.key);
                setError("");
              } catch {
                setError("Couldn’t save acknowledgment. Try again.");
              }
            }}
          >
            Acknowledge
          </button>,
        ])}
        empty="No outstanding reminders"
      />
      {error && (
        <p className="form-error" role="alert">
          {error}
        </p>
      )}
    </>
  );
}
