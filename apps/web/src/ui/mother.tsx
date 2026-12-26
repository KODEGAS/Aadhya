"use client";

import Image from "next/image";
import Link from "next/link";
import { useState } from "react";
import { format } from "date-fns";
import {
  ArrowRightIcon,
  BabyIcon,
  BellRingingIcon,
  CalendarDotsIcon,
  CaretLeftIcon,
  CaretRightIcon,
  HeartbeatIcon,
  PillIcon,
  ShieldCheckIcon,
} from "@phosphor-icons/react";
import { eddFromLmp, gestationalAge, trimester, type Medication } from "@/lib/demo/fixtures";
import { deriveGrowth, exactAge } from "@/lib/chdr/rules";
import { Card, Empty, Heading, IconTile, Stat, Status, Table, Tabs, date } from "./components";
import { Trend } from "./charts";
import { useWorkspace } from "./workspace";
import { careDate, careToday } from "./care-date";
import { childReminders, recordedVaccines, recordedVisits } from "./child-records";
import { ChildEntry } from "./chdr-entry";

function useMotherData() {
  const { data, identity } = useWorkspace();
  const pregnancy = data.clinical.pregnancies.find((item) => item.status === "ACTIVE");
  const visits = data.clinical.appointments;
  const upcoming = visits
    .filter((visit) => visit.status === "SCHEDULED" && visit.date >= careDate())
    .sort((a, b) => `${a.date}T${a.time}`.localeCompare(`${b.date}T${b.time}`));
  return { data, identity, pregnancy, visits, upcoming, meds: data.clinical.medications };
}

export function Mother({ screen, record }: { screen: string; record?: string | undefined }) {
  if (screen === "appointments") return <Appointments />;
  if (screen === "pregnancy") return <Journey />;
  if (screen === "medicines") return <Medicines />;
  if (screen === "child") return <Family record={record} />;
  return <MotherOverview />;
}

function MotherOverview() {
  const { data, identity, pregnancy, upcoming, meds } = useMotherData();
  const db = data.chdr;
  const child = db.children[0];
  const childName = child?.name;
  const childAlerts = childReminders(db).filter(
    (item) =>
      (item.childId === child?.id || item.appointmentId) && item.recipients.includes("MOTHER"),
  );
  const next = upcoming[0];
  const ga = pregnancy ? gestationalAge(pregnancy.lmp, careToday()) : null;
  const estimatedDue = pregnancy ? eddFromLmp(pregnancy.lmp) : null;
  const firstName = identity?.name.split(" ")[0];

  return (
    <>
      <Heading
        title={firstName ? `Welcome back, ${firstName}.` : "Welcome back."}
        subtitle="Your pregnancy and your child’s health at a glance."
        action={
          <span className="date-chip">
            <CalendarDotsIcon size={19} />
            {format(careToday(), "EEEE, d MMMM yyyy")}
          </span>
        }
      />
      {ga && estimatedDue ? (
        <section className="pregnancy-hero">
          <div className="hero-copy">
            <div className="hero-label">
              <HeartbeatIcon size={18} weight="duotone" />
              Your pregnancy
            </div>
            <h2>
              Week {ga.weeks}, day {ga.days}
            </h2>
            <p>
              Trimester {trimester(ga.weeks)} <span>·</span> Due{" "}
              <time dateTime={format(estimatedDue, "yyyy-MM-dd")}>
                {format(estimatedDue, "d MMM yyyy")}
              </time>
            </p>
            <div className="progress-caption">
              <span>Pregnancy progress</span>
              <strong>{Math.min(100, Math.round(ga.totalDays / 2.8))}%</strong>
            </div>
            <progress value={ga.totalDays} max={280} aria-label="Pregnancy progress" />
            <Link href="/mother/pregnancy" className="button primary">
              View pregnancy journey <ArrowRightIcon />
            </Link>
          </div>
          <div className="hero-decoration" aria-hidden="true">
            <i />
            <i />
          </div>
          <Image
            className="hero-art"
            src="/assets/maternal-hero.webp"
            width={640}
            height={420}
            alt=""
            priority
          />
        </section>
      ) : (
        <Card title="Pregnancy" subtitle="There is no active pregnancy in your record." />
      )}
      <div className="metric-grid three">
        <Stat
          label="Next clinic visit"
          value={next ? date(next.date, "d MMM") : "None scheduled"}
          detail={next ? `${next.time} · ${next.clinic}` : "Check your appointments"}
          icon={CalendarDotsIcon}
          href="/mother/appointments"
        />
        <Stat
          label="Active medicines"
          value={meds.length}
          detail={`${meds.filter((item) => !item.collected).length} ready for collection`}
          icon={PillIcon}
          tone="lilac"
          href="/mother/medicines"
        />
        <Stat
          label="Care status"
          value={pregnancy ? <Status value={pregnancy.risk} /> : "—"}
          detail={pregnancy?.riskFactors.join(", ") || "Routine follow-up"}
          icon={ShieldCheckIcon}
          tone="mint"
        />
      </div>
      <div className="overview-grid">
        <Card
          title="Upcoming appointments"
          subtitle="Your next scheduled visits"
          action={
            <Link className="text-link" href="/mother/appointments">
              View all <ArrowRightIcon />
            </Link>
          }
        >
          {upcoming.slice(0, 3).map((visit) => (
            <div className="appointment-row" key={visit.id}>
              <div className="day-tile">
                <strong>{date(visit.date, "d")}</strong>
                <span>{date(visit.date, "MMM")}</span>
              </div>
              <div>
                <strong>{visit.type}</strong>
                <p>
                  {visit.clinic} · {visit.time}
                </p>
              </div>
              <Status value={visit.status} />
            </div>
          ))}
        </Card>
        <Card className="child-card">
          <div className="child-card-content">
            <IconTile icon={BabyIcon} />
            <h2>Family CHDR</h2>
            <strong>{childName ?? "Child health record"}</strong>
            <p>
              {child
                ? `${Math.floor(exactAge(child.dob, careToday()).totalMonths)} months old · ${child.regNo}`
                : "Growth, vaccines and home visits"}
            </p>
            <Link className="text-link" href="/mother/child">
              View child record <ArrowRightIcon />
            </Link>
          </div>
          <Image src="/assets/empty-record.webp" alt="" width={144} height={120} />
        </Card>
      </div>
      <Card title="Reminders" action={<BellRingingIcon size={22} />}>
        {childAlerts.length > 0 ? (
          <div className="list-stack">
            {childAlerts.slice(0, 4).map((item) => (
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
          <p className="muted">No child health reminders to display.</p>
        )}
      </Card>
    </>
  );
}

function Appointments() {
  const { upcoming, visits } = useMotherData();
  const [filter, setFilter] = useState<"upcoming" | "past">("upcoming");
  const rows =
    filter === "upcoming"
      ? upcoming
      : visits.filter((visit) => visit.status !== "SCHEDULED" || visit.date < careDate());
  return (
    <>
      <Heading
        title="Appointments"
        subtitle="Review your upcoming appointments and past clinic visits."
      />
      <Card>
        <Tabs
          values={[
            ["upcoming", "Upcoming"],
            ["past", "Past visits"],
          ]}
          active={filter}
          onChange={setFilter}
        />
        <Table
          header={["Visit", "Date & time", "Clinic", "Care provider", "Status"]}
          rows={rows.map((visit) => [
            visit.id,
            <strong key="visit">{visit.type}</strong>,
            `${date(visit.date)} · ${visit.time}`,
            visit.clinic,
            visit.provider,
            <Status key="status" value={visit.status} />,
          ])}
        />
      </Card>
    </>
  );
}

function Journey() {
  const { pregnancy, data } = useMotherData();
  const ga = pregnancy ? gestationalAge(pregnancy.lmp, careToday()) : null;
  const [selectedWeek, setWeek] = useState<number>();
  if (!pregnancy || !ga)
    return (
      <Card>
        <Empty title="No active pregnancy recorded" />
      </Card>
    );
  const due = format(eddFromLmp(pregnancy.lmp), "d MMM yyyy");
  const week = selectedWeek ?? Math.min(40, Math.max(1, ga.weeks));
  const asWeightChart = data.clinical.weightTrend.map((entry) => ({
    label: `W${entry.week}`,
    value: entry.weight,
  }));
  return (
    <>
      <Heading
        title="Pregnancy journey"
        subtitle={`Estimated due date ${due}`}
        action={<Status value="Active" />}
      />
      <div className="overview-grid balanced">
        <Card
          title="Week by week"
          subtitle={`You’re currently at ${ga.weeks} weeks and ${ga.days} days.`}
        >
          <div className="week-step">
            <button
              className="icon-button"
              aria-label="Previous week"
              disabled={week === 1}
              onClick={() => setWeek(week - 1)}
            >
              <CaretLeftIcon />
            </button>
            <div>
              <span>Trimester {trimester(week)}</span>
              <strong>Week {week}</strong>
            </div>
            <button
              className="icon-button"
              aria-label="Next week"
              disabled={week === 40}
              onClick={() => setWeek(week + 1)}
            >
              <CaretRightIcon />
            </button>
          </div>
          <label className="range-label">
            Pregnancy week
            <input
              aria-label="Pregnancy week"
              type="range"
              min={1}
              max={40}
              value={week}
              onChange={(event) => setWeek(Number(event.target.value))}
            />
          </label>
          <div className="progress-caption">
            <span>Week 1</span>
            <span>Week 40</span>
          </div>
          <p className="note">
            {week === ga.weeks
              ? "Current week in your record."
              : week < ga.weeks
                ? "Earlier week in your pregnancy timeline."
                : "Upcoming week in your pregnancy timeline."}
          </p>
        </Card>
        <Card title="Maternal weight trend" subtitle="Recorded clinic measurements in kilograms">
          <Trend points={asWeightChart} name="Recorded weight" unit=" kg" />
        </Card>
      </div>
      <Card title="Pregnancy milestones">
        <div className="list-stack">
          {[
            ["1–13", "First trimester", "First visits and pregnancy dating"],
            ["14–27", "Second trimester", "Anomaly scan and follow-up visits"],
            ["28–40", "Third trimester", "Growth review and delivery preparation"],
          ].map(([weeks, label, description]) => (
            <div className="list-row" key={weeks}>
              <IconTile icon={HeartbeatIcon} />
              <div>
                <strong>{label}</strong>
                <p>{description}</p>
              </div>
              <span className="muted">Weeks {weeks}</span>
            </div>
          ))}
        </div>
      </Card>
    </>
  );
}

function Medicines() {
  const { meds } = useMotherData();
  const { mutate } = useWorkspace();
  const [busyId, setBusyId] = useState<string>();
  const [error, setError] = useState("");
  const [filter, setFilter] = useState<"all" | "pending" | "collected">("all");

  async function collect(item: Medication) {
    if (!item.fhirPatientId || !item.fhirRequestId || busyId) return;
    setBusyId(item.id);
    setError("");
    try {
      const now = new Date();
      const slotStart = now.toISOString();
      const slotEnd = new Date(now.getTime() + 30 * 60 * 1000).toISOString();
      await mutate("/medication-collections", "POST", {
        fhirPatientId: item.fhirPatientId,
        medicationRequestFhirId: item.fhirRequestId,
        slotStart,
        slotEnd,
      });
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Could not update collection status.");
    } finally {
      setBusyId(undefined);
    }
  }
  return (
    <>
      <Heading
        title="Medicines & supplements"
        subtitle="View prescriptions and collection status from your care team."
      />
      <Card>
        <Tabs
          values={[
            ["all", "All medicines"],
            ["pending", "To collect"],
            ["collected", "Collected"],
          ]}
          active={filter}
          onChange={setFilter}
        />
        <Table
          header={["Medicine", "Dose", "Frequency", "Dates", "Collection", "Action"]}
          rows={meds
            .filter((item) => filter === "all" || item.collected === (filter === "collected"))
            .map((item) => [
              item.id,
              <strong key="medicine">{item.name}</strong>,
              item.dose,
              item.frequency,
              `${date(item.start, "d MMM")} – ${date(item.end)}`,
              <Status
                key="status"
                value={item.collected ? "Collected" : item.collectionId ? "Booked" : "To collect"}
                tone={item.collected ? "green" : "amber"}
              />,
              item.collected || item.collectionId || !item.fhirRequestId ? null : (
                <button
                  className="button secondary"
                  type="button"
                  disabled={busyId !== undefined}
                  onClick={() => void collect(item)}
                >
                  {busyId === item.id ? "Saving…" : "Book collection"}
                </button>
              ),
            ])}
        />
        {error && (
          <p className="form-error" role="alert">
            {error}
          </p>
        )}
      </Card>
    </>
  );
}

const familyLabels = {
  en: {
    title: "Family CHDR",
    subtitle: "View the child health record shared by your midwife.",
    empty: "No linked child record",
    age: "Age",
    months: "months",
    birth: "Birth weight",
    latest: "Latest weight",
    growth: "Growth",
    vaccines: "Vaccinations",
    visits: "Home visits",
    nutrition: "Feeding & supplements",
    screening: "Screening & development",
    submitAssessment: "Submit screening answers",
    date: "Date",
    weight: "Weight",
    height: "Length / height",
    vaccine: "Vaccine",
    due: "Due",
    status: "Status",
    visit: "Visit",
    entry: "Entry",
    notes: "Notes",
    given: "Given",
    overdue: "Overdue",
    upcoming: "Upcoming",
    scheduled: "Scheduled",
    conditional: "Conditional",
    completed: "Completed",
    missed: "Missed",
    draft: "Draft",
    verified: "Verified",
    none: "No records to display.",
    born: "Born",
    reminders: "Reminders",
    critical: "Critical",
    warning: "Warning",
    info: "Information",
    vitamin_a: "Vitamin A",
    micronutrient: "Micronutrients",
    deworming: "Deworming",
  },
  si: {
    title: "පවුලේ ළමා සෞඛ්‍ය සටහන",
    subtitle: "පවුල් සෞඛ්‍ය සේවා නිලධාරිනිය බෙදාගත් ළමා සෞඛ්‍ය සටහන බලන්න.",
    empty: "සම්බන්ධිත ළමා සටහනක් නැත",
    age: "වයස",
    months: "මාස",
    birth: "උපත් බර",
    latest: "අලුත්ම බර",
    growth: "වර්ධනය",
    vaccines: "එන්නත්",
    visits: "නිවාස සංචාර",
    nutrition: "පෝෂණය සහ අතිරේක",
    screening: "පරීක්ෂණ සහ සංවර්ධනය",
    submitAssessment: "පරීක්ෂණ පිළිතුරු යවන්න",
    date: "දිනය",
    weight: "බර",
    height: "දිග / උස",
    vaccine: "එන්නත",
    due: "නියමිත",
    status: "තත්ත්වය",
    visit: "සංචාරය",
    entry: "සටහන",
    notes: "සටහන්",
    given: "ලබා දී ඇත",
    overdue: "කල් ඉකුත්",
    upcoming: "ඉදිරියේදී",
    scheduled: "සැලසුම් කර ඇත",
    conditional: "කොන්දේසි සහිත",
    completed: "සම්පූර්ණයි",
    missed: "මඟ හැරුණු",
    draft: "කෙටුම්පත",
    verified: "තහවුරු කළ",
    none: "පෙන්වීමට සටහන් නැත.",
    born: "උපන් දිනය",
    reminders: "මතක් කිරීම්",
    critical: "ඉහළ ප්‍රමුඛතාව",
    warning: "අවධානය අවශ්‍යයි",
    info: "තොරතුරු",
    vitamin_a: "විටමින් ඒ",
    micronutrient: "ක්ෂුද්‍ර පෝෂක",
    deworming: "පණු ප්‍රතිකාර",
  },
  ta: {
    title: "குடும்ப குழந்தை சுகாதாரப் பதிவு",
    subtitle: "மருத்துவச்சி பகிர்ந்துள்ள குழந்தை சுகாதாரப் பதிவைப் பாருங்கள்.",
    empty: "இணைக்கப்பட்ட குழந்தைப் பதிவு இல்லை",
    age: "வயது",
    months: "மாதங்கள்",
    birth: "பிறப்பு எடை",
    latest: "சமீபத்திய எடை",
    growth: "வளர்ச்சி",
    vaccines: "தடுப்பூசிகள்",
    visits: "வீட்டுப் பார்வைகள்",
    nutrition: "உணவு மற்றும் ஊட்டச்சத்துகள்",
    screening: "பரிசோதனை மற்றும் வளர்ச்சி",
    submitAssessment: "பரிசோதனை பதில்களைச் சமர்ப்பிக்கவும்",
    date: "திகதி",
    weight: "எடை",
    height: "நீளம் / உயரம்",
    vaccine: "தடுப்பூசி",
    due: "குறித்த திகதி",
    status: "நிலை",
    visit: "பார்வை",
    entry: "பதிவு",
    notes: "குறிப்புகள்",
    given: "வழங்கப்பட்டது",
    overdue: "காலம் கடந்தது",
    upcoming: "வரவுள்ளது",
    scheduled: "திட்டமிடப்பட்டது",
    conditional: "நிபந்தனைக்குட்பட்டது",
    completed: "நிறைவடைந்தது",
    missed: "தவறவிட்டது",
    draft: "வரைவு",
    verified: "சரிபார்க்கப்பட்டது",
    none: "காட்டுவதற்குப் பதிவுகள் இல்லை.",
    born: "பிறந்த நாள்",
    reminders: "நினைவூட்டல்கள்",
    critical: "அதிக முன்னுரிமை",
    warning: "கவனம் தேவை",
    info: "தகவல்",
    vitamin_a: "வைட்டமின் ஏ",
    micronutrient: "நுண்ணூட்டச்சத்துகள்",
    deworming: "குடற்புழு நீக்கம்",
  },
} as const;

type Language = keyof typeof familyLabels;
type FamilyTab = "growth" | "vaccines" | "visits" | "nutrition" | "screening" | "reminders";
const familyTabs: FamilyTab[] = [
  "growth",
  "vaccines",
  "visits",
  "nutrition",
  "screening",
  "reminders",
];

function Family({ record }: { record?: string | undefined }) {
  const [language, setLanguage] = useState<Language>("en");
  const [section, setSection] = useState<FamilyTab>("growth");
  const { data, identity } = useWorkspace();
  const [submittingAssessment, setSubmittingAssessment] = useState(false);
  const db = data.chdr;
  const linked = db.children;
  const child = record ? linked.find((entry) => entry.id === record) : linked[0];
  const t = familyLabels[language];
  const dateFormat = new Intl.DateTimeFormat({ en: "en-GB", si: "si-LK", ta: "ta-LK" }[language], {
    dateStyle: "medium",
    timeZone: "UTC",
  });
  const localizedDate = (value: string) => dateFormat.format(new Date(value));
  const localizedStatus = (value: string) => t[value.toLowerCase() as keyof typeof t] ?? value;
  const toneFor = (value: string) =>
    value === "OVERDUE" || value === "MISSED" || value === "CRITICAL"
      ? "red"
      : value === "WARNING" || value === "DUE"
        ? "amber"
        : value === "GIVEN" || value === "COMPLETED" || value === "VERIFIED"
          ? "green"
          : "pink";
  const languagePicker = (
    <Tabs
      values={[
        ["en", "English"],
        ["si", "සිංහල"],
        ["ta", "தமிழ்"],
      ]}
      active={language}
      onChange={setLanguage}
    />
  );
  if (!child)
    return (
      <div lang={language}>
        <Heading title={t.title} subtitle={t.subtitle} action={languagePicker} />
        <Card>
          <Empty title={t.empty} />
        </Card>
      </div>
    );
  const growthData = deriveGrowth(
    child,
    db.growth.filter((entry) => entry.childId === child.id),
  );
  const latest = growthData.at(-1);
  const vax = recordedVaccines(child, db);
  const forecast = db.forecasts?.[child.id];
  const home = recordedVisits(child, db);
  const healthAlerts = childReminders(db).filter(
    (item) => item.childId === child.id && item.recipients.includes("MOTHER"),
  );
  return (
    <div lang={language}>
      <Heading title={t.title} subtitle={t.subtitle} action={languagePicker} />
      <Card
        className="family-summary"
        title={child.name}
        subtitle={`${t.born} ${localizedDate(child.dob)} · ${child.regNo}`}
        action={<IconTile icon={BabyIcon} />}
      >
        {linked.length > 1 && (
          <div className="record-links">
            {linked.map((entry) => (
              <Link
                className={`button ${entry.id === child.id ? "primary" : "secondary"}`}
                key={entry.id}
                href={`/mother/child/${entry.id}`}
              >
                {entry.name}
              </Link>
            ))}
          </div>
        )}
        <dl className="facts">
          <div>
            <dt>{t.age}</dt>
            <dd>
              {Math.floor(exactAge(child.dob, careToday()).totalMonths)} {t.months}
            </dd>
          </div>
          <div>
            <dt>{t.birth}</dt>
            <dd>{child.birthWeightKg} kg</dd>
          </div>
          <div>
            <dt>{t.latest}</dt>
            <dd>{latest ? `${latest.rec.weightKg} kg` : "—"}</dd>
          </div>
        </dl>
      </Card>
      <Card>
        <Tabs
          values={familyTabs.map((key) => [key, t[key]] as const)}
          active={section}
          onChange={setSection}
        />
        {section === "growth" && (
          <Table
            empty={t.none}
            header={[t.date, t.weight, t.height]}
            rows={growthData.map(({ rec }) => [
              rec.id,
              localizedDate(rec.date),
              `${rec.weightKg} kg`,
              rec.heightCm ? `${rec.heightCm} cm` : "—",
            ])}
          />
        )}
        {section === "vaccines" && (
          <>
            {forecast && forecast.entries.length > 0 && (
              <Table
                header={[t.vaccine, t.due, t.status]}
                rows={forecast.entries.map((item) => [
                  item.code,
                  item.label,
                  item.due ? localizedDate(item.due) : "—",
                  <Status
                    key="v"
                    value={localizedStatus(item.status.replaceAll("_", " "))}
                    tone={toneFor(item.status)}
                  />,
                ])}
              />
            )}
            <Table
              empty={t.none}
              header={[t.vaccine, t.date, t.status]}
              rows={vax.map((item) => [
                item.def.code,
                item.def.vaccine,
                localizedDate(item.given.date),
                <Status key="v" value={localizedStatus(item.status)} tone={toneFor(item.status)} />,
              ])}
            />
          </>
        )}
        {section === "visits" && (
          <Table
            empty={t.none}
            header={[t.visit, t.date, t.status]}
            rows={home.map((item) => [
              item.n,
              item.n,
              localizedDate(item.date),
              <Status key="v" value={localizedStatus("COMPLETED")} tone="green" />,
            ])}
          />
        )}
        {section === "nutrition" && (
          <Table
            empty={t.none}
            header={[t.date, t.entry, t.notes]}
            rows={[
              ...db.feeding
                .filter((item) => item.childId === child.id)
                .map((item) => [item.id, localizedDate(item.date), item.slot, item.remarks ?? "—"]),
              ...db.supplements
                .filter((item) => item.childId === child.id)
                .map((item) => [
                  item.id,
                  localizedDate(item.date),
                  localizedStatus(item.type),
                  item.quantity ?? "—",
                ]),
            ]}
          />
        )}
        {section === "screening" && (
          <>
            {!identity.preview && (
              <button className="button secondary" onClick={() => setSubmittingAssessment(true)}>
                {t.submitAssessment}
              </button>
            )}
            <Table
              empty={t.none}
              header={[t.date, t.entry, t.status]}
              rows={db.assessments
                .filter((item) => item.childId === child.id)
                .map((item) => [
                  item.id,
                  localizedDate(item.date),
                  `${item.kind} · ${item.slot} ${t.months}`,
                  <Status
                    key="v"
                    value={localizedStatus(item.status)}
                    tone={toneFor(item.status)}
                  />,
                ])}
            />
          </>
        )}
        {section === "reminders" && (
          <Table
            empty={t.none}
            header={[t.date, t.entry, t.status]}
            rows={healthAlerts.map((item) => [
              item.key,
              localizedDate(item.date),
              localizedStatus(item.detail || item.type.replaceAll("_", " ")),
              <Status
                key="v"
                value={localizedStatus(item.severity)}
                tone={toneFor(item.severity)}
              />,
            ])}
          />
        )}
      </Card>
      {submittingAssessment && (
        <ChildEntry
          child={child}
          section="screening"
          onClose={() => setSubmittingAssessment(false)}
        />
      )}
    </div>
  );
}
