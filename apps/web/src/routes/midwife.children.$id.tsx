import { createFileRoute, notFound, Link } from "@tanstack/react-router";
import { useState } from "react";
import { PageHeader, Panel, StatusBadge } from "@/components/layout/app-shell";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import {
  deriveGrowth,
  exactAge,
  growthConcern,
  vaccineRows,
  visitRows,
  slotsFor,
  notifications,
} from "@/lib/chdr/rules";
import {
  DENTAL_SLOTS,
  FEEDING_SLOTS,
  SUPPLEMENT_SLOTS,
  SUPPLEMENT_TYPES,
} from "@/lib/chdr/schedule";
import { getDB, insert, useDB, type AssessmentRec, type Answer } from "@/lib/chdr/store";
import { QUESTIONS } from "@/lib/chdr/questions";
import { curve, SD_LINES } from "@/lib/who/who";
import {
  LineChart,
  Line,
  XAxis,
  YAxis,
  Tooltip,
  CartesianGrid,
  ResponsiveContainer,
  Legend,
} from "recharts";

export const Route = createFileRoute("/midwife/children/$id")({
  ssr: false,
  loader: ({ params }) => {
    const child = getDB().children.find((c) => c.id === params.id);
    if (!child) throw notFound();
    return { child };
  },
  component: ChildRecord,
});

function ChildRecord() {
  const { child } = Route.useLoaderData();
  const db = useDB();
  const [tab, setTab] = useState("overview");
  const [weight, setWeight] = useState("");
  const [height, setHeight] = useState("");
  const [measureDate, setMeasureDate] = useState(new Date().toISOString().slice(0, 10));
  const [method, setMethod] = useState<"RECUMBENT" | "STANDING">("RECUMBENT");
  const [vCode, setVCode] = useState("");
  const [vDate, setVDate] = useState(new Date().toISOString().slice(0, 10));
  const [batch, setBatch] = useState("");
  const [visitN, setVisitN] = useState("1");
  const [visitDate, setVisitDate] = useState(new Date().toISOString().slice(0, 10));
  const [feedSlot, setFeedSlot] = useState("bf2m");
  const [feedEbf, setFeedEbf] = useState<"YES" | "NO">("YES");
  const [feedCf, setFeedCf] = useState<"YES" | "NO">("NO");
  const [suppType, setSuppType] = useState<(typeof SUPPLEMENT_TYPES)[number]>("VITAMIN_A");
  const [suppSlot, setSuppSlot] = useState("6");
  const [suppDate, setSuppDate] = useState(new Date().toISOString().slice(0, 10));
  const [assessKind, setAssessKind] = useState<AssessmentRec["kind"]>("development");
  const [assessSlot, setAssessSlot] = useState("2");
  const [answers, setAnswers] = useState<Record<string, Answer>>({});
  const [teeth, setTeeth] = useState("0");
  const [dentalSlot, setDentalSlot] = useState("6");
  const [riskDesc, setRiskDesc] = useState("");
  const [riskCode, setRiskCode] = useState("HOUSEHOLD");
  const [message, setMessage] = useState("");
  const age = exactAge(child.dob);
  const growth = deriveGrowth(
    child,
    db.growth.filter((x) => x.childId === child.id),
  );
  const last = growth.at(-1);
  const vaccines = vaccineRows(child, db.vaccines);
  const visits = visitRows(child, db);
  const questions = QUESTIONS.filter((q) => q.kind === assessKind && q.slot === Number(assessSlot));
  const setAnswer = (id: string, a: Answer) => setAnswers((p) => ({ ...p, [id]: a }));
  const note = (s: string) => {
    setMessage(s);
    window.setTimeout(() => setMessage(""), 3500);
  };
  function addGrowth(e: React.FormEvent) {
    e.preventDefault();
    const w = Number(weight),
      h = height ? Number(height) : undefined;
    if (
      !Number.isFinite(w) ||
      w < 0.5 ||
      w > 40 ||
      (h !== undefined && (!Number.isFinite(h) || h < 35 || h > 130)) ||
      measureDate < child.dob ||
      measureDate > new Date().toISOString().slice(0, 10) ||
      db.growth.some((x) => x.childId === child.id && x.date === measureDate)
    ) {
      note("Check values and date. One growth record per child per date.");
      return;
    }
    insert("growth", {
      childId: child.id,
      date: measureDate,
      weightKg: w,
      method,
      ...(h !== undefined && { heightCm: h }),
    });
    setWeight("");
    setHeight("");
    note("Growth measurement added to this browser preview.");
  }
  function addVax(e: React.FormEvent) {
    e.preventDefault();
    if (
      !vCode ||
      !batch.trim() ||
      vDate < child.dob ||
      db.vaccines.some((x) => x.childId === child.id && x.code === vCode)
    ) {
      note("Select a vaccine, batch and valid unique record.");
      return;
    }
    insert("vaccines", {
      childId: child.id,
      code: vCode,
      date: vDate,
      batch,
      officer: "Assigned PHM",
    });
    setVCode("");
    setBatch("");
    note("Vaccination added to preview.");
  }
  function addVisit(e: React.FormEvent) {
    e.preventDefault();
    const n = Number(visitN);
    if (db.visits.some((x) => x.childId === child.id && x.n === n)) {
      note("That home visit number is already recorded.");
      return;
    }
    insert("visits", {
      childId: child.id,
      n,
      date: visitDate,
      skin: "Not recorded",
      eyes: "Not recorded",
      cord: "Not recorded",
      ebf: feedEbf,
      attachment: "GOOD",
      stool: "Not recorded",
    });
    note("Home visit added to preview.");
  }
  function addAssessment(e: React.FormEvent) {
    e.preventDefault();
    if (!questions.length) {
      note("No questions configured for this assessment age.");
      return;
    }
    const missing = questions.some((q) => !answers[q.id]);
    if (missing) {
      note("Answer every question before saving.");
      return;
    }
    insert("assessments", {
      childId: child.id,
      kind: assessKind,
      slot: Number(assessSlot),
      date: new Date().toISOString().slice(0, 10),
      observer: "PHM",
      answers,
      status: "DRAFT",
      referral: "NONE",
    });
    setAnswers({});
    note("Assessment saved as draft for clinical verification.");
  }
  function addDental(e: React.FormEvent) {
    e.preventDefault();
    insert("dental", {
      childId: child.id,
      slotMonths: Number(dentalSlot),
      date: new Date().toISOString().slice(0, 10),
      teeth: Number(teeth),
      condition: "HEALTHY",
    });
    note("Dental observation added. Edit the record if unhealthy.");
  }
  function addRisk(e: React.FormEvent) {
    e.preventDefault();
    if (!riskDesc.trim()) return;
    insert("risks", {
      childId: child.id,
      code: riskCode,
      description: riskDesc,
      identified: new Date().toISOString().slice(0, 10),
      visitDates: [],
      status: "OPEN",
    });
    setRiskDesc("");
    note("Risk factor added.");
  }
  const chartData = (() => {
    const rows = curve("wfa", child.sex, 0, 1856);
    return rows.map((p) => ({
      age: Math.round((p.x / 30.4375) * 10) / 10,
      ...Object.fromEntries(SD_LINES.map((z) => [`sd${z}`, p[`sd${z}`]])),
    }));
  })();
  const growthChart = [
    ...chartData,
    ...growth.map((g) => ({ age: g.ageDays / 30.4375, measured: g.rec.weightKg })),
  ].sort((a, b) => a.age - b.age);
  return (
    <>
      <PageHeader
        title={child.name}
        subtitle={`Registration ${child.regNo} · ${age.years}y ${age.months}m ${age.days}d · Mother: ${child.motherName}`}
        actions={
          <Link
            to="/midwife/children"
            className="text-sm font-semibold text-primary hover:underline"
          >
            ← Child registry
          </Link>
        }
      />
      {message && (
        <div role="status" className="mb-4 rounded-lg border bg-muted p-3 text-sm">
          {message}
        </div>
      )}
      <div className="mb-5 grid gap-3 sm:grid-cols-4">
        {[
          ["Birth weight", child.birthWeightKg + " kg"],
          ["Latest weight", last ? last.rec.weightKg + " kg" : "—"],
          ["Growth records", growth.length],
          ["Open alerts", notifications(db).filter((n) => n.childId === child.id).length],
        ].map(([k, v]) => (
          <div key={String(k)} className="surface p-4">
            <p className="text-xs text-muted-foreground">{k}</p>
            <p className="font-display text-xl font-semibold">{v}</p>
          </div>
        ))}
      </div>
      <Tabs value={tab} onValueChange={setTab}>
        <TabsList className="mb-4 flex h-auto flex-wrap">
          <TabsTrigger value="overview">Overview</TabsTrigger>
          <TabsTrigger value="growth">Growth</TabsTrigger>
          <TabsTrigger value="vaccines">Vaccines</TabsTrigger>
          <TabsTrigger value="visits">Home visits</TabsTrigger>
          <TabsTrigger value="feeding">Feeding</TabsTrigger>
          <TabsTrigger value="screening">Screening & development</TabsTrigger>
          <TabsTrigger value="dental">Dental</TabsTrigger>
          <TabsTrigger value="risks">Risks & special care</TabsTrigger>
          <TabsTrigger value="history">Audit history</TabsTrigger>
        </TabsList>
        <TabsContent value="overview">
          <div className="grid gap-5 lg:grid-cols-2">
            <Panel title="Birth and household details">
              <dl className="grid grid-cols-2 gap-3 text-sm">
                {[
                  ["Date of birth", child.dob],
                  ["Sex", child.sex],
                  ["Birth hospital", child.birthHospital],
                  ["Birth length", child.birthLengthCm + " cm"],
                  ["Breastfed in first hour", child.bfFirstHour],
                  ["Hypothyroidism screened", child.hypothyroidScreened],
                  ["MOH", child.moh],
                  ["PHM area", child.phmArea],
                  ["Assigned PHM", child.phmId],
                  ["Address", child.address],
                ].map(([k, v]) => (
                  <div key={k}>
                    <dt className="text-muted-foreground">{k}</dt>
                    <dd className="font-medium">{v || "—"}</dd>
                  </div>
                ))}
              </dl>
            </Panel>
            <Panel title="Care timeline">
              <ul className="space-y-2 text-sm">
                {[
                  ...db.growth
                    .filter((x) => x.childId === child.id)
                    .map((x) => ({ date: x.date, label: `Growth: ${x.weightKg} kg` })),
                  ...db.vaccines
                    .filter((x) => x.childId === child.id)
                    .map((x) => ({ date: x.date, label: `Vaccine: ${x.code}` })),
                  ...db.assessments
                    .filter((x) => x.childId === child.id)
                    .map((x) => ({ date: x.date, label: `${x.kind} assessment` })),
                ]
                  .sort((a, b) => b.date.localeCompare(a.date))
                  .slice(0, 12)
                  .map((x, i) => (
                    <li key={i} className="flex justify-between border-b py-2">
                      <span>{x.label}</span>
                      <span className="text-muted-foreground">{x.date}</span>
                    </li>
                  ))}
              </ul>
            </Panel>
          </div>
        </TabsContent>
        <TabsContent value="growth">
          <div className="grid gap-5 lg:grid-cols-[1.5fr_1fr]">
            <Panel title="WHO weight-for-age reference (0–60 months)">
              <div className="h-80">
                <ResponsiveContainer>
                  <LineChart data={growthChart}>
                    <CartesianGrid strokeDasharray="3 3" />
                    <XAxis
                      dataKey="age"
                      type="number"
                      domain={[0, 60]}
                      label={{ value: "Age (months)", position: "insideBottom", offset: -5 }}
                    />
                    <YAxis />
                    <Tooltip />
                    <Legend />
                    {SD_LINES.map((z) => (
                      <Line
                        key={z}
                        dataKey={`sd${z}`}
                        name={`${z} SD`}
                        dot={false}
                        strokeWidth={1}
                        strokeDasharray={z === 0 ? "0" : "4 3"}
                      />
                    ))}
                    <Line
                      dataKey="measured"
                      name="Measured weight"
                      stroke="var(--primary)"
                      strokeWidth={3}
                      connectNulls
                      dot
                    />
                  </LineChart>
                </ResponsiveContainer>
              </div>
              <p className="mt-2 text-xs text-muted-foreground">
                WHO reference bands and measured values. Review flags support—not replace—clinical
                assessment.
              </p>
            </Panel>
            <Panel title="Add measurement">
              <form onSubmit={addGrowth} className="space-y-3">
                <label className="block text-sm">
                  Date
                  <Input
                    type="date"
                    value={measureDate}
                    onChange={(e) => setMeasureDate(e.target.value)}
                    required
                  />
                </label>
                <label className="block text-sm">
                  Weight (kg)
                  <Input
                    type="number"
                    step="0.01"
                    min="0.5"
                    max="40"
                    value={weight}
                    onChange={(e) => setWeight(e.target.value)}
                    required
                  />
                </label>
                <label className="block text-sm">
                  Length / height (cm)
                  <Input
                    type="number"
                    step="0.1"
                    value={height}
                    onChange={(e) => setHeight(e.target.value)}
                  />
                </label>
                <label className="block text-sm">
                  Method
                  <select
                    className="h-10 w-full rounded-md border bg-background px-3"
                    value={method}
                    onChange={(e) => setMethod(e.target.value as typeof method)}
                  >
                    <option value="RECUMBENT">Recumbent length</option>
                    <option value="STANDING">Standing height</option>
                  </select>
                </label>
                <Button type="submit" className="w-full">
                  Save measurement
                </Button>
              </form>
              {last && (
                <div className="mt-4 space-y-2 text-sm">
                  <p>
                    Latest WFA:{" "}
                    <StatusBadge
                      status={last.wfa === "N" ? "SUCCESS" : "WARNING"}
                      label={last.wfa ?? "Unavailable"}
                    />
                  </p>
                  <p>
                    HFA: {last.hfa ?? "—"} · WFH: {last.wfh ?? "—"}
                  </p>
                  {growthConcern(last) && (
                    <p className="text-warning">Growth requires PHM review.</p>
                  )}
                </div>
              )}
            </Panel>
          </div>
        </TabsContent>
        <TabsContent value="vaccines">
          <div className="grid gap-5 lg:grid-cols-2">
            <Panel title="Configured vaccination schedule">
              <ul className="divide-y">
                {vaccines.map((v) => (
                  <li
                    key={v.def.code}
                    className="flex items-center justify-between gap-3 py-2 text-sm"
                  >
                    <div>
                      <b>
                        {v.def.vaccine} {v.def.dose}
                      </b>
                      <p className="text-xs text-muted-foreground">
                        {v.given
                          ? `Given ${v.given.date}`
                          : v.due
                            ? `Due ${v.due}`
                            : "Due after prerequisite"}
                      </p>
                    </div>
                    <StatusBadge status={v.status} />
                  </li>
                ))}
              </ul>
            </Panel>
            <Panel title="Record administered vaccine">
              <form onSubmit={addVax} className="space-y-3">
                <label className="block text-sm">
                  Vaccine
                  <select
                    className="h-10 w-full rounded-md border bg-background px-3"
                    value={vCode}
                    onChange={(e) => setVCode(e.target.value)}
                    required
                  >
                    <option value="">Select vaccine</option>
                    {vaccines
                      .filter((v) => !v.given)
                      .map((v) => (
                        <option key={v.def.code} value={v.def.code}>
                          {v.def.vaccine} {v.def.dose}
                        </option>
                      ))}
                  </select>
                </label>
                <label className="block text-sm">
                  Administration date
                  <Input
                    type="date"
                    value={vDate}
                    onChange={(e) => setVDate(e.target.value)}
                    required
                  />
                </label>
                <label className="block text-sm">
                  Batch number
                  <Input value={batch} onChange={(e) => setBatch(e.target.value)} required />
                </label>
                <Button type="submit">Save vaccination</Button>
              </form>
            </Panel>
          </div>
        </TabsContent>
        <TabsContent value="visits">
          <div className="grid gap-5 lg:grid-cols-2">
            <Panel title="Newborn home visit schedule">
              <ul className="divide-y">
                {visits.map((v) => (
                  <li key={v.n} className="flex justify-between py-3 text-sm">
                    <span>
                      Visit {v.n} · {v.start} – {v.end}
                    </span>
                    <StatusBadge status={v.status} />
                  </li>
                ))}
              </ul>
            </Panel>
            <Panel title="Record home visit">
              <form onSubmit={addVisit} className="space-y-3">
                <label className="block text-sm">
                  Visit number
                  <select
                    className="h-10 w-full rounded-md border bg-background px-3"
                    value={visitN}
                    onChange={(e) => setVisitN(e.target.value)}
                  >
                    {visits.map((v) => (
                      <option key={v.n} value={v.n}>
                        Visit {v.n}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="block text-sm">
                  Visit date
                  <Input
                    type="date"
                    value={visitDate}
                    onChange={(e) => setVisitDate(e.target.value)}
                  />
                </label>
                <Button type="submit">Record visit</Button>
              </form>
            </Panel>
          </div>
        </TabsContent>
        <TabsContent value="feeding">
          <div className="grid gap-5 lg:grid-cols-2">
            <Panel title="Feeding history">
              <ul className="divide-y">
                {db.feeding
                  .filter((x) => x.childId === child.id)
                  .map((x) => (
                    <li key={x.id} className="py-2 text-sm">
                      {x.slot} · {x.date} · EBF {x.ebf ?? "—"} · Complementary feeding {x.cf ?? "—"}
                    </li>
                  ))}
              </ul>
            </Panel>
            <Panel title="Record feeding assessment">
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  insert("feeding", {
                    childId: child.id,
                    slot: feedSlot,
                    date: new Date().toISOString().slice(0, 10),
                    ebf: feedEbf,
                    cf: feedCf,
                  });
                  note("Feeding assessment added.");
                }}
                className="space-y-3"
              >
                <label className="block text-sm">
                  Age slot
                  <select
                    className="h-10 w-full rounded-md border bg-background px-3"
                    value={feedSlot}
                    onChange={(e) => setFeedSlot(e.target.value)}
                  >
                    {FEEDING_SLOTS.map((s) => (
                      <option key={s.id} value={s.id}>
                        {s.ageMonths} months
                      </option>
                    ))}
                  </select>
                </label>
                <label className="block text-sm">
                  Exclusive breastfeeding
                  <select
                    className="h-10 w-full rounded-md border bg-background px-3"
                    value={feedEbf}
                    onChange={(e) => setFeedEbf(e.target.value as typeof feedEbf)}
                  >
                    <option value="YES">Yes</option>
                    <option value="NO">No</option>
                  </select>
                </label>
                <label className="block text-sm">
                  Complementary feeding
                  <select
                    className="h-10 w-full rounded-md border bg-background px-3"
                    value={feedCf}
                    onChange={(e) => setFeedCf(e.target.value as typeof feedCf)}
                  >
                    <option value="YES">Yes</option>
                    <option value="NO">No</option>
                  </select>
                </label>
                <Button type="submit">Save feeding record</Button>
              </form>
            </Panel>
            <Panel title="Supplementation">
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  insert("supplements", {
                    childId: child.id,
                    type: suppType,
                    slotMonths: Number(suppSlot),
                    date: suppDate,
                    worker: "Assigned PHM",
                  });
                  note("Supplement record added.");
                }}
                className="space-y-3"
              >
                <label className="block text-sm">
                  Type
                  <select
                    className="h-10 w-full rounded-md border bg-background px-3"
                    value={suppType}
                    onChange={(e) => setSuppType(e.target.value as typeof suppType)}
                  >
                    {SUPPLEMENT_TYPES.map((s) => (
                      <option key={s} value={s}>
                        {s.replaceAll("_", " ")}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="block text-sm">
                  Age slot (months)
                  <select
                    className="h-10 w-full rounded-md border bg-background px-3"
                    value={suppSlot}
                    onChange={(e) => setSuppSlot(e.target.value)}
                  >
                    {SUPPLEMENT_SLOTS.map((s) => (
                      <option key={s} value={s}>
                        {s}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="block text-sm">
                  Date
                  <Input
                    type="date"
                    value={suppDate}
                    onChange={(e) => setSuppDate(e.target.value)}
                  />
                </label>
                <Button type="submit">Save supplement</Button>
              </form>
            </Panel>
          </div>
        </TabsContent>
        <TabsContent value="screening">
          <div className="grid gap-5 lg:grid-cols-2">
            <Panel title="Record vision, hearing or developmental assessment">
              <form onSubmit={addAssessment} className="space-y-3">
                <div className="grid gap-3 sm:grid-cols-2">
                  <label className="text-sm">
                    Assessment
                    <select
                      className="h-10 w-full rounded-md border bg-background px-3"
                      value={assessKind}
                      onChange={(e) => {
                        setAssessKind(e.target.value as typeof assessKind);
                        setAnswers({});
                      }}
                    >
                      <option value="development">Development</option>
                      <option value="vision">Vision</option>
                      <option value="hearing">Hearing</option>
                    </select>
                  </label>
                  <label className="text-sm">
                    Age slot
                    <select
                      className="h-10 w-full rounded-md border bg-background px-3"
                      value={assessSlot}
                      onChange={(e) => {
                        setAssessSlot(e.target.value);
                        setAnswers({});
                      }}
                    >
                      {slotsFor(assessKind).map((s) => (
                        <option key={s} value={s}>
                          {s} months
                        </option>
                      ))}
                    </select>
                  </label>
                </div>
                <div className="max-h-[28rem] space-y-3 overflow-y-auto">
                  {questions.map((q) => (
                    <div key={q.id} className="rounded-lg border p-3">
                      <p className="mb-2 text-sm">{q.text}</p>
                      <div className="flex gap-4 text-sm">
                        {(["YES", "NO", "NA"] as Answer[]).map((a) => (
                          <label key={a} className="flex items-center gap-1">
                            <input
                              type="radio"
                              name={q.id}
                              checked={answers[q.id] === a}
                              onChange={() => setAnswer(q.id, a)}
                            />
                            {a}
                          </label>
                        ))}
                      </div>
                    </div>
                  ))}
                </div>
                <Button type="submit" disabled={!questions.length}>
                  Save draft assessment
                </Button>
              </form>
            </Panel>
            <Panel title="Previous assessments">
              <ul className="divide-y">
                {db.assessments
                  .filter((x) => x.childId === child.id)
                  .map((a) => (
                    <li key={a.id} className="flex justify-between py-3 text-sm">
                      <span>
                        {a.kind} · {a.slot}m · {a.date}
                      </span>
                      <StatusBadge status={a.status} />
                    </li>
                  ))}
              </ul>
              <p className="mt-3 text-xs text-muted-foreground">
                Draft assessments require review and verification by the responsible clinical
                officer.
              </p>
            </Panel>
          </div>
        </TabsContent>
        <TabsContent value="dental">
          <div className="grid gap-5 lg:grid-cols-2">
            <Panel title="Dental history">
              <ul className="divide-y">
                {db.dental
                  .filter((x) => x.childId === child.id)
                  .map((x) => (
                    <li key={x.id} className="py-2 text-sm">
                      {x.slotMonths} months · {x.date} · {x.teeth} teeth · {x.condition}
                    </li>
                  ))}
              </ul>
            </Panel>
            <Panel title="Record dental observation">
              <form onSubmit={addDental} className="space-y-3">
                <label className="block text-sm">
                  Age slot
                  <select
                    className="h-10 w-full rounded-md border bg-background px-3"
                    value={dentalSlot}
                    onChange={(e) => setDentalSlot(e.target.value)}
                  >
                    {DENTAL_SLOTS.map((s) => (
                      <option key={s} value={s}>
                        {s} months
                      </option>
                    ))}
                  </select>
                </label>
                <label className="block text-sm">
                  Number of erupted teeth
                  <Input
                    type="number"
                    min="0"
                    max="32"
                    value={teeth}
                    onChange={(e) => setTeeth(e.target.value)}
                  />
                </label>
                <Button type="submit">Save dental record</Button>
              </form>
            </Panel>
          </div>
        </TabsContent>
        <TabsContent value="risks">
          <div className="grid gap-5 lg:grid-cols-2">
            <Panel title="Household risks">
              <form onSubmit={addRisk} className="space-y-3">
                <label className="block text-sm">
                  Risk category
                  <Input value={riskCode} onChange={(e) => setRiskCode(e.target.value)} />
                </label>
                <label className="block text-sm">
                  Description
                  <textarea
                    className="min-h-20 w-full rounded-md border bg-background p-3"
                    value={riskDesc}
                    onChange={(e) => setRiskDesc(e.target.value)}
                    required
                  />
                </label>
                <Button type="submit">Add risk</Button>
              </form>
              <ul className="mt-4 divide-y">
                {db.risks
                  .filter((x) => x.childId === child.id)
                  .map((r) => (
                    <li key={r.id} className="flex justify-between py-2 text-sm">
                      <span>{r.description}</span>
                      <StatusBadge status={r.status} />
                    </li>
                  ))}
              </ul>
            </Panel>
            <Panel title="Special care records">
              <ul className="divide-y">
                {db.special
                  .filter((x) => x.childId === child.id)
                  .map((s) => (
                    <li key={s.id} className="py-2 text-sm">
                      {s.date} · {s.concern} · {s.condition}
                    </li>
                  ))}
              </ul>
              <p className="mt-3 text-xs text-muted-foreground">
                Record referral and special-care follow-up in the designated clinical workflow after
                clinical review.
              </p>
            </Panel>
          </div>
        </TabsContent>
        <TabsContent value="history">
          <Panel title="Audit trail">
            <ul className="divide-y">
              {db.audit
                .filter((a) => a.childId === child.id)
                .slice()
                .reverse()
                .map((a) => (
                  <li key={a.id} className="flex justify-between gap-3 py-2 text-sm">
                    <span>
                      {a.action} · {a.collection} · {a.by}
                    </span>
                    <span className="text-muted-foreground">{new Date(a.at).toLocaleString()}</span>
                  </li>
                ))}
            </ul>
          </Panel>
        </TabsContent>
      </Tabs>
    </>
  );
}
