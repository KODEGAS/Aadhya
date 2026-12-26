import { notifications } from "@/lib/chdr/rules";
import { VACCINE_SCHEDULE } from "@/lib/chdr/schedule";
import type { ChildRec, DB } from "@/lib/chdr/store";
import { careToday } from "./care-date";

export function recordedVaccines(child: ChildRec, db: DB) {
  return db.vaccines
    .filter((given) => given.childId === child.id)
    .sort((a, b) => a.date.localeCompare(b.date))
    .map((given) => ({
      given,
      def: VACCINE_SCHEDULE.find(({ code }) => code === given.code) ?? {
        code: given.code,
        vaccine: given.code,
        dose: "",
      },
      status: "GIVEN" as const,
    }));
}

export function recordedVisits(child: ChildRec, db: DB) {
  return db.visits
    .filter((row) => row.childId === child.id)
    .sort((a, b) => a.date.localeCompare(b.date));
}

export function childReminders(db: DB) {
  if (db.reminders) return db.reminders.filter((item) => !db.acks[item.key]);
  return notifications(db, careToday()).filter(
    (item) => (item.type === "FOLLOW_UP" || item.type === "SUPPLEMENT_DUE") && !db.acks[item.key],
  );
}
