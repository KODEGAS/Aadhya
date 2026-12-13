import { useState } from "react";
import { Panel, StatusBadge } from "@/components/layout/app-shell";
import { useDB } from "@/lib/chdr/store";
import { deriveGrowth, exactAge, notifications, vaccineRows, visitRows } from "@/lib/chdr/rules";
import { labels, type Language } from "@/lib/chdr/locales/labels";

const extra: Record<string, [string, string, string]> = {
  childRecord: ["Child health record", "ළමා සෞඛ්‍ය සටහන", "குழந்தை சுகாதாரப் பதிவு"],
  age: ["Age", "වයස", "வயது"],
  birthWeight: ["Birth weight", "උපත් බර", "பிறப்பு நிறை"],
  latestWeight: [
    "Latest recorded weight",
    "අවසන් වරට සටහන් කළ බර",
    "இறுதியாகப் பதிவு செய்யப்பட்ட நிறை",
  ],
  growth: ["Growth measurements", "වර්ධන මිනුම්", "வளர்ச்சி அளவீடுகள்"],
  vaccines: ["Vaccinations", "එන්නත්", "தடுப்பூசிகள்"],
  homeVisits: ["Home visits", "නිවාස සංචාර", "வீட்டு வருகைகள்"],
  feeding: ["Feeding and nutrition", "පෝෂණය සහ ආහාර", "உணவு மற்றும் போசாக்கு"],
  supplements: ["Supplements", "අතිරේක", "துணைப்பொருட்கள்"],
  screening: ["Development and screening", "සංවර්ධනය සහ පරීක්ෂණ", "வளர்ச்சி மற்றும் பரிசோதனைகள்"],
  date: ["Date", "දිනය", "திகதி"],
  weight: ["Weight", "බර", "நிறை"],
  height: ["Length / height", "දිග / උස", "நீளம் / உயரம்"],
  noRecords: [
    "No records have been shared yet.",
    "තවමත් වාර්තා කිසිවක් බෙදාගෙන නැත.",
    "இதுவரை பதிவுகள் எதுவும் பகிரப்படவில்லை.",
  ],
  status: ["Status", "තත්ත්වය", "நிலை"],
  due: ["Due", "නියමිත", "நிலுவை"],
  given: ["Given", "ලබා දී ඇත", "வழங்கப்பட்டது"],
  visit: ["Visit", "සංචාරය", "வருகை"],
  months: ["months", "මාස", "மாதங்கள்"],
  records: ["Records", "වාර්තා", "பதிவுகள்"],
  parentNote: [
    "These records are entered by your Public Health Midwife. Contact your PHM if anything looks incorrect. This page is a read-only family view.",
    "මෙම වාර්තා ඔබගේ පවුල් සෞඛ්‍ය සේවා නිලධාරිනිය විසින් ඇතුළත් කරනු ලැබේ. වැරදි තොරතුරක් තිබේ නම් ඇය අමතන්න. මෙය කියවීමට පමණක් වන පවුල් දසුනකි.",
    "இந்தப் பதிவுகள் உங்கள் குடும்ப நல உத்தியோகத்தரால் உள்ளிடப்படுகின்றன. தவறாக இருந்தால் அவரைத் தொடர்புகொள்ளவும். இது வாசிக்க மட்டும் கூடிய குடும்பப் பார்வையாகும்.",
  ],
  noChild: [
    "No child health record is linked to this mother account yet.",
    "මෙම මවගේ ගිණුමට තවම ළමා සෞඛ්‍ය වාර්තාවක් සම්බන්ධ කර නැත.",
    "இந்தத் தாயின் கணக்குடன் குழந்தை சுகாதாரப் பதிவு இன்னும் இணைக்கப்படவில்லை.",
  ],
};
const t = (key: string, lang: Language) =>
  (extra[key] ?? labels[key] ?? [key, key, key])[lang === "en" ? 0 : lang === "si" ? 1 : 2];

export function ChdrChildSummary({ childId }: { childId: string }) {
  const db = useDB();
  const [lang, setLang] = useState<Language>("en");
  const child = db.children.find((c) => c.id === childId);
  if (!child)
    return (
      <Panel>
        <p className="text-sm text-muted-foreground">{t("noChild", lang)}</p>
      </Panel>
    );
  const growth = deriveGrowth(
    child,
    db.growth.filter((x) => x.childId === child.id),
  );
  const latest = growth.at(-1);
  const vaccines = vaccineRows(child, db.vaccines);
  const visits = visitRows(child, db);
  const feeding = db.feeding
    .filter((x) => x.childId === child.id)
    .sort((a, b) => b.date.localeCompare(a.date));
  const supplements = db.supplements
    .filter((x) => x.childId === child.id)
    .sort((a, b) => b.date.localeCompare(a.date));
  const assessments = db.assessments
    .filter((x) => x.childId === child.id)
    .sort((a, b) => b.date.localeCompare(a.date));
  const age = exactAge(child.dob);
  const alerts = notifications(db).filter((n) => n.childId === child.id);
  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="font-display text-xl font-semibold">{t("childRecord", lang)}</h2>
          <p className="text-sm text-muted-foreground">{t("parentNote", lang)}</p>
        </div>
        <label className="text-sm">
          <span className="sr-only">Language</span>
          <select
            aria-label="Language / භාෂාව / மொழி"
            className="h-9 rounded-md border bg-background px-3"
            value={lang}
            onChange={(e) => setLang(e.target.value as Language)}
          >
            <option value="en">English</option>
            <option value="si">සිංහල</option>
            <option value="ta">தமிழ்</option>
          </select>
        </label>
      </div>
      <div className="grid gap-3 sm:grid-cols-3">
        <div className="surface p-4">
          <p className="text-xs text-muted-foreground">{t("age", lang)}</p>
          <p className="font-display text-xl font-semibold">
            {age.years}y {age.months}m {age.days}d
          </p>
        </div>
        <div className="surface p-4">
          <p className="text-xs text-muted-foreground">{t("birthWeight", lang)}</p>
          <p className="font-display text-xl font-semibold">{child.birthWeightKg} kg</p>
        </div>
        <div className="surface p-4">
          <p className="text-xs text-muted-foreground">{t("latestWeight", lang)}</p>
          <p className="font-display text-xl font-semibold">
            {latest ? latest.rec.weightKg + " kg" : "—"}
          </p>
        </div>
      </div>
      {alerts.length > 0 && (
        <Panel title={t("status", lang)}>
          <ul className="space-y-2">
            {alerts.map((a) => (
              <li key={a.key} className="flex flex-wrap items-center justify-between gap-2 text-sm">
                <span>
                  {a.detail} · {a.date}
                </span>
                <StatusBadge status={a.severity} />
              </li>
            ))}
          </ul>
        </Panel>
      )}
      <div className="grid gap-5 lg:grid-cols-2">
        <Panel title={t("growth", lang)}>
          {growth.length ? (
            <div className="overflow-x-auto">
              <table className="w-full text-sm">
                <thead>
                  <tr className="border-b text-left">
                    <th className="py-2">{t("date", lang)}</th>
                    <th>{t("weight", lang)}</th>
                    <th>{t("height", lang)}</th>
                  </tr>
                </thead>
                <tbody>
                  {growth
                    .slice()
                    .reverse()
                    .map((g) => (
                      <tr key={g.rec.id} className="border-b">
                        <td className="py-2">{g.rec.date}</td>
                        <td>{g.rec.weightKg} kg</td>
                        <td>{g.rec.heightCm ? g.rec.heightCm + " cm" : "—"}</td>
                      </tr>
                    ))}
                </tbody>
              </table>
            </div>
          ) : (
            <p className="text-sm text-muted-foreground">{t("noRecords", lang)}</p>
          )}
        </Panel>
        <Panel title={t("vaccines", lang)}>
          {vaccines.length ? (
            <ul className="divide-y">
              {vaccines.map((v) => (
                <li
                  key={v.def.code}
                  className="flex items-center justify-between gap-3 py-2 text-sm"
                >
                  <div>
                    <p className="font-medium">
                      {v.def.vaccine} {v.def.dose}
                    </p>
                    <p className="text-xs text-muted-foreground">
                      {v.given
                        ? t("given", lang) + " · " + v.given.date
                        : v.due
                          ? t("due", lang) + " · " + v.due
                          : "—"}
                    </p>
                  </div>
                  <StatusBadge status={v.status} />
                </li>
              ))}
            </ul>
          ) : (
            <p className="text-sm text-muted-foreground">{t("noRecords", lang)}</p>
          )}
        </Panel>
        <Panel title={t("homeVisits", lang)}>
          {visits.length ? (
            <ul className="divide-y">
              {visits.map((v) => (
                <li key={v.n} className="flex justify-between gap-3 py-2 text-sm">
                  <span>
                    {t("visit", lang)} {v.n} · {v.start}–{v.end}
                  </span>
                  <StatusBadge status={v.status} />
                </li>
              ))}
            </ul>
          ) : (
            <p className="text-sm text-muted-foreground">{t("noRecords", lang)}</p>
          )}
        </Panel>
        <Panel title={t("feeding", lang)}>
          {feeding.length ? (
            <ul className="divide-y">
              {feeding.map((f) => (
                <li key={f.id} className="py-2 text-sm">
                  {f.date} · EBF: {f.ebf ?? "—"} · Complementary feeding: {f.cf ?? "—"}
                </li>
              ))}
            </ul>
          ) : (
            <p className="text-sm text-muted-foreground">{t("noRecords", lang)}</p>
          )}
        </Panel>
        <Panel title={t("supplements", lang)}>
          {supplements.length ? (
            <ul className="divide-y">
              {supplements.map((s) => (
                <li key={s.id} className="py-2 text-sm">
                  {s.date} · {s.type.replaceAll("_", " ")} · {s.slotMonths} {t("months", lang)}
                </li>
              ))}
            </ul>
          ) : (
            <p className="text-sm text-muted-foreground">{t("noRecords", lang)}</p>
          )}
        </Panel>
        <Panel title={t("screening", lang)}>
          {assessments.length ? (
            <ul className="divide-y">
              {assessments.map((a) => (
                <li key={a.id} className="flex items-center justify-between gap-3 py-2 text-sm">
                  <span>
                    {a.kind} · {a.slot}m · {a.date}
                  </span>
                  <StatusBadge status={a.status} />
                </li>
              ))}
            </ul>
          ) : (
            <p className="text-sm text-muted-foreground">{t("noRecords", lang)}</p>
          )}
        </Panel>
      </div>
    </div>
  );
}
