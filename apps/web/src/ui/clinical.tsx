"use client";

import Link from "next/link";
import { useState } from "react";
import {
  ActivityIcon,
  ArrowRightIcon,
  BabyIcon,
  BellRingingIcon,
  BuildingsIcon,
  CalendarDotsIcon,
  CheckIcon,
  ClipboardTextIcon,
  DownloadSimpleIcon,
  FileCodeIcon,
  MagnifyingGlassIcon,
  UsersIcon,
  WarningCircleIcon,
} from "@phosphor-icons/react";
import {
  ageYears,
  attendanceRate,
  clinicSummary,
  gestationalAge,
  riskBreakdown,
} from "@/lib/demo/fixtures";
import {
  Card,
  csv,
  date,
  downloadText,
  Drawer,
  Empty,
  Heading,
  IconTile,
  Stat,
  Status,
  Table,
  Tabs,
} from "./components";
import { Trend } from "./charts";
import { api, useWorkspace } from "./workspace";
import { ClinicalAction } from "./clinical-actions";
import { careDate, careToday } from "./care-date";
import { ChdrReview } from "./chdr-review";
import type { Base } from "@/lib/chdr/store";

export function Clinical({ screen, record }: { screen: string; record?: string | undefined }) {
  if (screen === "patients") return record ? <PatientProfile id={record} /> : <PatientRegistry />;
  if (screen === "pregnancies")
    return record ? <PregnancyDetail id={record} key={record} /> : <Pregnancies />;
  if (screen === "alerts") return <Triage />;
  if (screen === "clinics") return <Clinics />;
  if (screen === "reports") return <Reports />;
  return <ClinicalOverview />;
}

function ClinicalOverview() {
  const { data } = useWorkspace();
  const { appointments, pregnancies } = data.clinical;
  const active = pregnancies.filter((entry) => entry.status === "ACTIVE");
  const unread = data.alerts.filter((item) => !item.acknowledged);
  return (
    <>
      <Heading
        title="Clinical overview"
        subtitle="Your maternal caseload, visits and priority alerts."
        action={
          <Link className="button primary" href="/clinical/patients">
            <UsersIcon />
            Patient registry
          </Link>
        }
      />
      <div className="metric-grid four">
        <Stat
          label="Active pregnancies"
          value={active.length}
          detail="Across your clinic?s caseload"
          icon={ActivityIcon}
          href="/clinical/pregnancies"
        />
        <Stat
          label="High-risk pregnancies"
          value={active.filter((item) => item.risk === "HIGH").length}
          detail="Flagged for clinical review"
          icon={WarningCircleIcon}
          tone="amber"
        />
        <Stat
          label="Visit attendance"
          value={`${attendanceRate(appointments)}%`}
          detail="Completed scheduled visits"
          icon={CalendarDotsIcon}
          tone="mint"
          href="/clinical/reports"
        />
        <Stat
          label="Open alerts"
          value={unread.length}
          detail="Awaiting acknowledgment"
          icon={BellRingingIcon}
          tone="lilac"
          href="/clinical/alerts"
        />
      </div>
      <div className="overview-grid">
        <Card title="Maternal registrations" subtitle="Monthly registrations in your clinic">
          <RegistrationTrend />
        </Card>
        <Card
          title="Priority alerts"
          action={
            <Link className="text-link" href="/clinical/alerts">
              Open triage <ArrowRightIcon />
            </Link>
          }
        >
          {unread.length === 0 ? (
            <Empty title="No open alerts" />
          ) : (
            <div className="list-stack">
              {unread.slice(0, 4).map((item) => (
                <div className="list-row" key={item.id}>
                  <div>
                    <strong>{item.title}</strong>
                    <p>
                      {item.patientName} · {date(item.date)}
                    </p>
                  </div>
                  <Status value={item.severity} />
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>
      <Card
        title="Maternal risk distribution"
        subtitle="Current monitoring categories across your clinic?s caseload"
      >
        <RiskDistribution />
      </Card>
      <Card title="Clinic visits" subtitle="Upcoming appointments in your clinic?s caseload">
        <Table
          header={["Patient", "Visit", "Date", "Clinic"]}
          rows={appointments
            .filter((entry) => entry.status === "SCHEDULED" && entry.date >= careDate())
            .slice(0, 5)
            .map((entry) => [
              entry.id,
              <Link
                key="patient"
                className="text-link"
                href={`/clinical/patients/${entry.patientId}`}
              >
                {entry.patientName}
              </Link>,
              entry.type,
              date(entry.date),
              entry.clinic,
            ])}
        />
      </Card>
    </>
  );
}

function RegistrationTrend() {
  const {
    data: {
      clinical: { registrationsByMonth },
    },
  } = useWorkspace();
  return (
    <Trend
      points={registrationsByMonth.map((item) => ({ label: item.month, value: item.count }))}
      name="Registrations"
      unit=""
    />
  );
}

function RiskDistribution() {
  const { data } = useWorkspace();
  const levels = riskBreakdown(data.clinical.pregnancies);
  const total = levels.reduce((sum, entry) => sum + entry.count, 0);
  const labels = { LOW: "Normal", MODERATE: "Monitoring", HIGH: "High risk" };
  return (
    <div className="risk-bars">
      {levels.map((entry) => (
        <div key={entry.risk}>
          <div>
            <Status value={entry.risk} />
            <strong>{entry.count}</strong>
          </div>
          <progress
            className={`risk-${entry.risk.toLowerCase()}`}
            max={total || 1}
            value={entry.count}
            aria-label={labels[entry.risk]}
          />
        </div>
      ))}
    </div>
  );
}

function PatientRegistry() {
  const {
    data: {
      clinical: { mothers, pregnancies },
    },
  } = useWorkspace();
  const [q, setQuery] = useState("");
  const [risk, setRisk] = useState("all");
  const matches = mothers.filter(
    (item) =>
      (risk === "all" || item.risk === risk) &&
      `${item.name} ${item.opd} ${item.clinic}`.toLowerCase().includes(q.trim().toLowerCase()),
  );
  return (
    <>
      <Heading
        title="Patient registry"
        subtitle="Find maternal records by name, OPD number or clinic."
        action={<ClinicalAction kind="mother" />}
      />
      <Card>
        <div className="filter-bar">
          <label className="search">
            <MagnifyingGlassIcon />
            <input
              placeholder="Search by name or OPD number"
              aria-label="Search patients"
              value={q}
              onChange={(e) => setQuery(e.target.value)}
            />
          </label>
          <label className="inline-field">
            Risk
            <select value={risk} onChange={(e) => setRisk(e.target.value)}>
              <option value="all">All levels</option>
              <option value="LOW">Normal</option>
              <option value="MODERATE">Monitoring</option>
              <option value="HIGH">High risk</option>
            </select>
          </label>
          <span className="result-count">{matches.length} patients</span>
        </div>
        <Table
          header={["Patient", "OPD number", "Gestation", "Clinic", "Assigned midwife", "Risk"]}
          rows={matches.map((item) => {
            const entry = pregnancies.find(
              (row) => row.motherId === item.id && row.status === "ACTIVE",
            );
            return [
              item.id,
              <Link key="patient" className="text-link" href={`/clinical/patients/${item.id}`}>
                {item.name}
              </Link>,
              item.opd,
              entry ? `${gestationalAge(entry.lmp, careToday()).weeks} weeks` : "—",
              item.clinic,
              item.midwife,
              <Status key="risk" value={item.risk} />,
            ];
          })}
          empty="No patients match these filters."
        />
      </Card>
    </>
  );
}

function PatientProfile({ id }: { id: string }) {
  const { data, mutate, identity } = useWorkspace();
  const { mothers, pregnancies, appointments, medications, children } = data.clinical;
  const [preview, setPreview] = useState(false);
  const [patientExport, setPatientExport] = useState("");
  const [error, setError] = useState("");
  const [exportLoading, setExportLoading] = useState(false);
  const [review, setReview] = useState<{ record: Base; kind: "assessments" | "dental" }>();
  const patient = mothers.find((mother) => mother.id === id);
  if (!patient)
    return (
      <Card>
        <Empty
          title="Patient record unavailable"
          action={
            <Link className="button secondary" href="/clinical/patients">
              Back to patient registry
            </Link>
          }
        />
      </Card>
    );
  const entries = pregnancies.filter((entry) => entry.motherId === id);
  const profileVisits = appointments.filter((item) => item.patientId === id);
  const patientMeds = medications.filter((item) => item.patientId === id);
  const dependents = children.filter((item) => item.motherId === id);
  const linkedChildren = new Map(dependents.map((child) => [child.id, child.name]));
  const reviewables = [
    ...data.chdr.assessments.map((record) => ({
      record,
      kind: "assessments" as const,
      label: record.kind,
      status: record.status,
    })),
    ...data.chdr.dental.map((record) => ({
      record,
      kind: "dental" as const,
      label: "Dental",
      status: record.status ?? "DRAFT",
    })),
  ].filter(({ record }) => linkedChildren.has(record.childId));
  async function loadExport(everything: boolean) {
    setPreview(true);
    setError("");
    setExportLoading(true);
    setPatientExport("");
    try {
      const json = await api(`/fhir/Patient/${id}${everything ? "/$everything" : ""}`);
      setPatientExport(JSON.stringify(json, null, 2));
    } catch (error) {
      setError(error instanceof Error ? error.message : "Could not retrieve the FHIR record.");
    } finally {
      setExportLoading(false);
    }
  }
  async function change(path: string, body: object, method: "POST" | "PATCH" = "PATCH") {
    setError("");
    try {
      await mutate(path, method, body);
    } catch (error) {
      setError(error instanceof Error ? error.message : "Could not save this update.");
    }
  }
  return (
    <>
      <Heading
        title={patient.name}
        subtitle={`Longitudinal maternal profile · ${patient.opd}`}
        back={{ href: "/clinical/patients", label: "Patient registry" }}
        action={
          <button className="button primary" onClick={() => void loadExport(false)}>
            <FileCodeIcon />
            FHIR export
          </button>
        }
      />
      {error && !preview && (
        <p className="form-error" role="alert">
          {error}
        </p>
      )}
      <Card title="Patient summary" action={<Status value={patient.risk} />}>
        <dl className="facts">
          <div>
            <dt>Age</dt>
            <dd>{ageYears(patient.dob, careToday())} years</dd>
          </div>
          <div>
            <dt>Blood group</dt>
            <dd>{patient.bloodGroup}</dd>
          </div>
          <div>
            <dt>District</dt>
            <dd>{patient.district}</dd>
          </div>
          <div>
            <dt>Assigned midwife</dt>
            <dd>{patient.midwife}</dd>
          </div>
          <div>
            <dt>Clinic</dt>
            <dd>{patient.clinic}</dd>
          </div>
        </dl>
      </Card>
      <div className="overview-grid balanced">
        <Card title="Pregnancy history" action={<ClinicalAction kind="pregnancy" patientId={id} />}>
          <div className="list-stack">
            {entries.map((entry) => (
              <Link
                className="list-row text-link"
                href={`/clinical/pregnancies/${entry.id}`}
                key={entry.id}
              >
                <IconTile icon={ActivityIcon} />
                <div>
                  <strong>Pregnancy {entry.id.toUpperCase()}</strong>
                  <p>
                    G{entry.gravida} P{entry.para} · LMP {date(entry.lmp)}
                  </p>
                </div>
                <Status value={entry.status} />
                <ArrowRightIcon />
              </Link>
            ))}
          </div>
          {entries.length === 0 && <Empty title="No pregnancy entries" />}
        </Card>
        <Card title="Linked children">
          <div className="list-stack">
            {dependents.map((child) => (
              <div className="list-row" key={child.id}>
                <IconTile icon={BabyIcon} />
                <div>
                  <strong>{child.name}</strong>
                  <p>
                    Born {date(child.dob)} · {child.birthWeightKg} kg
                  </p>
                </div>
              </div>
            ))}
          </div>
          {dependents.length === 0 && <Empty title="No linked children" />}
        </Card>
      </div>
      <Card title="Clinical observations">
        <Observations ids={entries.map((entry) => entry.id)} />
      </Card>
      {dependents.length > 0 && (
        <Card title="Child assessments">
          <Table
            header={["Child", "Assessment", "Date", "Status", "Action"]}
            rows={reviewables.map(({ record, kind, label, status }) => [
              record.id,
              linkedChildren.get(record.childId),
              label,
              date(record.date),
              <Status key="s" value={status} />,
              identity.role === "DOCTOR" && !identity.preview && record.version ? (
                <button
                  key="verify"
                  className="button secondary"
                  onClick={() => setReview({ record, kind })}
                >
                  Verify as doctor
                </button>
              ) : (
                "—"
              ),
            ])}
            empty="No assessments recorded for linked children."
          />
        </Card>
      )}
      {review && (
        <ChdrReview
          childId={review.record.childId}
          record={review.record}
          kind={review.kind}
          verify
          onClose={() => setReview(undefined)}
        />
      )}
      <div className="overview-grid balanced">
        <Card title="Appointments" action={<ClinicalAction kind="appointment" patientId={id} />}>
          <Table
            header={["Visit", "Date", "Status", "Actions"]}
            rows={profileVisits.map((item) => [
              item.id,
              item.type,
              date(item.date),
              <Status key="s" value={item.status} />,
              item.status === "SCHEDULED" ? (
                <div key="action">
                  <select
                    aria-label={`Update ${item.type}`}
                    value=""
                    onChange={(e) => {
                      const actions = {
                        COMPLETED: "complete",
                        MISSED: "no-show",
                        CANCELLED: "cancel",
                      } as const;
                      const next = e.target.value as keyof typeof actions;
                      if (next) {
                        if (identity.preview)
                          void change(`/appointments/${item.id}`, { status: next });
                        else void change(`/appointments/${item.id}/${actions[next]}`, {}, "POST");
                      }
                    }}
                  >
                    <option value="">Update</option>
                    <option value="COMPLETED">Completed</option>
                    <option value="MISSED">Missed</option>
                    <option value="CANCELLED">Cancel</option>
                  </select>
                  {!identity.preview && (
                    <ClinicalAction kind="reschedule" patientId={id} appointmentId={item.id} />
                  )}
                </div>
              ) : (
                "—"
              ),
            ])}
          />
        </Card>
        <Card title="Medicines" action={<ClinicalAction kind="medication" patientId={id} />}>
          <Table
            header={["Medicine", "Dose", "Collection", "Actions"]}
            rows={patientMeds.map((item) => [
              item.id,
              item.name,
              item.dose,
              <Status key="s" value={item.collected ? "Collected" : "Pending"} />,
              (identity.preview || (item.collectionId && !item.collected)) && (
                <button
                  key="action"
                  className="button subtle"
                  onClick={() => {
                    if (identity.preview)
                      void change(`/medications/${item.id}/collection`, {
                        collected: !item.collected,
                      });
                    else
                      void change(
                        `/medication-collections/${item.collectionId}/collect`,
                        {},
                        "POST",
                      );
                  }}
                >
                  {item.collected ? "Mark pending" : "Mark collected"}
                </button>
              ),
            ])}
          />
        </Card>
      </div>
      {preview && (
        <Drawer
          title="FHIR export preview"
          description="Read synthetic records from the local FHIR R4 server."
          onClose={() => setPreview(false)}
        >
          <div className="form-actions">
            <button className="button secondary" onClick={() => void loadExport(false)}>
              Patient
            </button>
            <button className="button secondary" onClick={() => void loadExport(true)}>
              Longitudinal bundle
            </button>
          </div>
          {exportLoading && <p role="status">Loading FHIR records…</p>}
          {error && (
            <p className="form-error" role="alert">
              {error}
            </p>
          )}
          {patientExport && <pre className="code-preview">{patientExport}</pre>}
          <button
            className="button primary"
            disabled={!patientExport}
            onClick={() => downloadText(`adhya-${id}.json`, patientExport, "application/fhir+json")}
          >
            <DownloadSimpleIcon />
            Download FHIR JSON
          </button>
        </Drawer>
      )}
    </>
  );
}

function Pregnancies() {
  const {
    data: {
      clinical: { mothers, pregnancies },
    },
  } = useWorkspace();
  const [status, setStatus] = useState<"all" | "active" | "completed">("all");
  return (
    <>
      <Heading
        title="Pregnancies"
        subtitle="Open a pregnancy to review observations and care history."
      />
      <Card>
        <Tabs
          values={[
            ["all", "All pregnancies"],
            ["active", "Active"],
            ["completed", "Completed"],
          ]}
          active={status}
          onChange={setStatus}
        />
        <Table
          header={["Patient", "Pregnancy", "Last menstrual period", "Status", "Risk"]}
          rows={pregnancies
            .filter(
              (item) => status === "all" || (item.status === "ACTIVE") === (status === "active"),
            )
            .map((item) => [
              item.id,
              <Link key="p" className="text-link" href={`/clinical/pregnancies/${item.id}`}>
                {mothers.find((mother) => mother.id === item.motherId)?.name ?? item.motherId}
              </Link>,
              `G${item.gravida} P${item.para}`,
              date(item.lmp),
              <Status key="status" value={item.status} />,
              <Status key="risk" value={item.risk} />,
            ])}
        />
      </Card>
    </>
  );
}

const detailTabs = [
  ["observations", "Observations"],
  ["ultrasound", "Ultrasound"],
  ["delivery", "Delivery"],
  ["postpartum", "Postpartum"],
] as const;
type PregnancyTab = (typeof detailTabs)[number][0];

function Observations({ ids }: { ids: string[] }) {
  const {
    data: {
      clinical: { observations },
    },
  } = useWorkspace();
  return (
    <Table
      header={["Date", "Observation", "Value", "LOINC", "Recorded by", "Flag"]}
      rows={observations
        .filter((item) => ids.includes(item.pregnancyId))
        .map((item) => [
          item.id,
          date(item.date),
          item.type,
          `${item.value} ${item.unit}`,
          item.loinc,
          item.recordedBy,
          <Status key="f" value={item.flag ? "Monitoring" : "Normal"} />,
        ])}
    />
  );
}

function PregnancyDetail({ id }: { id: string }) {
  const {
    data: {
      clinical: { mothers, pregnancies, ultrasounds, deliveries, postpartumVisits },
    },
  } = useWorkspace();
  const [tab, setTab] = useState<PregnancyTab>("observations");
  const entry = pregnancies.find((item) => item.id === id);
  if (!entry)
    return (
      <Card>
        <Empty
          title="Pregnancy record unavailable"
          action={
            <Link className="button secondary" href="/clinical/pregnancies">
              Back to pregnancies
            </Link>
          }
        />
      </Card>
    );
  const patient = mothers.find((mother) => mother.id === entry.motherId);
  return (
    <>
      <Heading
        title={`${patient?.name ?? "Patient"} · pregnancy`}
        subtitle={`G${entry.gravida} P${entry.para} · LMP ${date(entry.lmp)}`}
        back={{ href: "/clinical/pregnancies", label: "Pregnancies" }}
        action={<Status value={entry.risk} />}
      />
      <Card action={<ClinicalAction kind={tab} pregnancyId={id} />}>
        <Tabs values={detailTabs} active={tab} onChange={setTab} />
        {tab === "observations" && <Observations ids={[id]} />}
        {tab === "ultrasound" && (
          <Table
            header={["Date", "Scan", "Gestation", "Fetal heart rate", "EFW", "Findings"]}
            rows={ultrasounds
              .filter((item) => item.pregnancyId === id)
              .map((item) => [
                item.id,
                date(item.date),
                item.type,
                `${item.gaWeeks} weeks`,
                `${item.heartRate} bpm`,
                item.efwGrams ? `${item.efwGrams} g` : "—",
                `${item.findings} · ${item.sonographer}`,
              ])}
          />
        )}
        {tab === "delivery" && (
          <Table
            header={["Date & time", "Facility", "Mode", "Blood loss", "Newborn", "APGAR 1 / 5 min"]}
            rows={deliveries
              .filter((item) => item.pregnancyId === id)
              .map((item) => [
                item.date,
                `${date(item.date)} · ${item.time}`,
                item.facility,
                item.mode,
                `${item.bloodLossMl} mL`,
                `${item.baby.sex} · ${item.baby.weightKg} kg`,
                `${item.baby.apgar1} / ${item.baby.apgar5}`,
              ])}
          />
        )}
        {tab === "postpartum" && (
          <Table
            header={["Visit", "Blood pressure", "Temperature", "Breastfeeding", "EPDS", "Provider"]}
            rows={postpartumVisits
              .filter((item) => item.pregnancyId === id)
              .map((item) => [
                item.id,
                `${date(item.date)} · Day ${item.dayAfterBirth}`,
                item.bp,
                `${item.temperatureC} °C`,
                item.breastfeeding,
                item.epds,
                item.provider,
              ])}
          />
        )}
      </Card>
    </>
  );
}

function Triage() {
  const { data, mutate } = useWorkspace();
  const [error, setError] = useState("");
  const [filter, setFilter] = useState<"open" | "all" | "closed">("open");
  const [selected, select] = useState<string>();
  const item = data.alerts.find((entry) => entry.id === selected);
  const visible = data.alerts.filter(
    (entry) => filter === "all" || entry.acknowledged === (filter === "closed"),
  );
  async function acknowledge(id: string) {
    setError("");
    try {
      await mutate(`/alerts/${id}/acknowledge`, "POST");
    } catch (error) {
      setError(error instanceof Error ? error.message : "Could not acknowledge this alert.");
    }
  }
  return (
    <>
      <Heading
        title="Alerts & triage"
        subtitle="Review alerts and record acknowledgment in the audit trail."
      />
      <Card>
        <Tabs
          values={[
            ["open", "Open alerts"],
            ["closed", "Acknowledged"],
            ["all", "All alerts"],
          ]}
          active={filter}
          onChange={setFilter}
        />
        {visible.length === 0 ? (
          <Empty title="No alerts in this view" />
        ) : (
          <div className="list-stack">
            {visible.map((entry) => (
              <div className="triage-row" key={entry.id}>
                <IconTile
                  icon={WarningCircleIcon}
                  tone={entry.severity === "CRITICAL" ? "amber" : "pink"}
                />
                <div>
                  <strong>{entry.title}</strong>
                  <p>
                    {entry.patientName} · {date(entry.date)}
                  </p>
                  <p>{entry.detail}</p>
                </div>
                <Status
                  value={entry.acknowledged ? "Acknowledged" : entry.severity}
                  tone={entry.acknowledged ? "green" : undefined}
                />
                <button className="button secondary" onClick={() => select(entry.id)}>
                  Review alert
                </button>
              </div>
            ))}
          </div>
        )}
      </Card>
      {item && (
        <Drawer
          title={item.title}
          description={`${item.patientName} · ${date(item.date)}`}
          onClose={() => select(undefined)}
        >
          <p>{item.detail}</p>
          <Status value={item.severity} />
          {!item.acknowledged && (
            <button className="button primary" onClick={() => void acknowledge(item.id)}>
              <CheckIcon />
              Acknowledge alert
            </button>
          )}
          {error && (
            <p className="form-error" role="alert">
              {error}
            </p>
          )}
          <Card title="Audit trail">
            <Table
              header={["Time", "Actor", "Action"]}
              rows={data.audit
                .filter((row) => row.resource === `Alert/${item.id}`)
                .map((row) => [row.at, date(row.at, "d MMM yyyy, HH:mm"), row.actor, row.action])}
              empty="No acknowledgment recorded yet."
            />
          </Card>
        </Drawer>
      )}
    </>
  );
}

function Clinics() {
  const {
    data: {
      clinical: { clinics, mothers, appointments },
    },
  } = useWorkspace();
  const [query, setQuery] = useState("");
  const filtered = clinics.filter((item) =>
    `${item.name} ${item.district} ${item.type}`.toLowerCase().includes(query.toLowerCase().trim()),
  );
  return (
    <>
      <Heading title="Clinics" subtitle="Clinic directory and operational summaries." />
      <label className="search standalone">
        <MagnifyingGlassIcon />
        <input
          placeholder="Search clinics"
          aria-label="Search clinics"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
        />
      </label>
      <div className="tile-grid">
        {filtered.map((clinic) => {
          const summary = clinicSummary(clinic.name, mothers, appointments);
          return (
            <Card
              key={clinic.id}
              title={clinic.name}
              subtitle={`${clinic.type} · ${clinic.district}`}
              action={<IconTile icon={BuildingsIcon} tone="mint" />}
            >
              <p className="muted">{clinic.address}</p>
              <p>
                <strong>Lead</strong> {clinic.lead}
              </p>
              <p className="muted">{clinic.sessions.join(" · ")}</p>
              <dl className="facts">
                <div>
                  <dt>Patients</dt>
                  <dd>{summary.mothers}</dd>
                </div>
                <div>
                  <dt>Upcoming</dt>
                  <dd>{summary.upcoming}</dd>
                </div>
                <div>
                  <dt>High risk</dt>
                  <dd>{summary.highRisk}</dd>
                </div>
              </dl>
            </Card>
          );
        })}
      </div>
      {filtered.length === 0 && (
        <Card>
          <Empty title="No clinics match your search" />
        </Card>
      )}
    </>
  );
}

function Reports() {
  const {
    data: {
      clinical: { clinics, mothers, appointments, pregnancies, deliveries },
    },
  } = useWorkspace();
  const active = pregnancies.filter((entry) => entry.status === "ACTIVE");
  const rows = clinics.map((clinic) => {
    const summary = clinicSummary(clinic.name, mothers, appointments);
    return [
      clinic.name,
      summary.mothers,
      summary.highRisk,
      summary.upcoming,
      summary.missed,
    ] as const;
  });
  const labels = ["Clinic", "Patients", "High risk", "Upcoming", "Missed"];
  return (
    <>
      <Heading
        title="Clinical reports"
        subtitle="Caseload and activity summaries from synthetic records."
        action={
          <button
            className="button primary"
            onClick={() => downloadText("adhya-clinics.csv", csv([labels, ...rows]), "text/csv")}
          >
            <DownloadSimpleIcon />
            Download CSV
          </button>
        }
      />
      <div className="metric-grid three">
        <Stat
          label="Active pregnancies"
          value={active.length}
          detail="Current caseload"
          icon={ActivityIcon}
        />
        <Stat
          label="Recorded deliveries"
          value={deliveries.length}
          detail="Across your clinic?s records"
          icon={BabyIcon}
          tone="mint"
        />
        <Stat
          label="Attendance"
          value={`${attendanceRate(appointments)}%`}
          detail="Clinic visit completion"
          icon={ClipboardTextIcon}
          tone="lilac"
        />
      </div>
      <Card title="Registration activity">
        <RegistrationTrend />
      </Card>
      <Card title="Clinic breakdown">
        <Table header={labels} rows={rows.map((row) => [row[0], ...row])} />
      </Card>
    </>
  );
}
