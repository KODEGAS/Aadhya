import { parseISO } from "date-fns";

const clinicCalendar = new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Colombo" });

export function careDate() {
  return clinicCalendar.format(new Date());
}

export function careToday() {
  return parseISO(careDate());
}
