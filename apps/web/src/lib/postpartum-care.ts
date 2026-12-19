import { addDays, differenceInCalendarDays, parseISO, startOfDay } from "date-fns";
import { POSTNATAL_SCHEDULE, type PostpartumVisit } from "@/lib/demo/fixtures";

export type PostnatalContactStatus = "COMPLETED" | "MISSED" | "UPCOMING";

export function postnatalContacts(
  birthDate: string,
  visits: readonly Pick<PostpartumVisit, "dayAfterBirth">[],
  today: Date = new Date(),
) {
  const birth = startOfDay(parseISO(birthDate));
  const currentDay = startOfDay(today);
  return POSTNATAL_SCHEDULE.map((contact) => {
    const completed = visits.some(
      (visit) => visit.dayAfterBirth >= contact.from && visit.dayAfterBirth <= contact.to,
    );
    const pastWindow = differenceInCalendarDays(currentDay, addDays(birth, contact.to)) > 0;
    return {
      ...contact,
      dueDate: addDays(birth, contact.day),
      status: completed
        ? ("COMPLETED" as const)
        : pastWindow
          ? ("MISSED" as const)
          : ("UPCOMING" as const),
    };
  });
}
