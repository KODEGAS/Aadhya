/** Configurable clinical schedules. Booklet (CHDR) transcription — NOT confirmation of current national policy. */
export const VACCINE_SCHEDULE_VERSION = "CHDR-booklet-v1 (pending clinical approval)";

export interface VaccineDef {
  code: string;
  vaccine: string;
  dose: string;
  ageMonths: number;
  conditional?: boolean;
  femaleOnly?: boolean;
  afterCode?: string;
}
export const VACCINE_SCHEDULE: VaccineDef[] = [
  { code: "BCG", vaccine: "BCG", dose: "1", ageMonths: 0 },
  { code: "PENTA1", vaccine: "Pentavalent", dose: "1", ageMonths: 2 },
  { code: "OPV1", vaccine: "OPV", dose: "1", ageMonths: 2 },
  { code: "FIPV1", vaccine: "fIPV", dose: "1", ageMonths: 2 },
  { code: "PENTA2", vaccine: "Pentavalent", dose: "2", ageMonths: 4 },
  { code: "OPV2", vaccine: "OPV", dose: "2", ageMonths: 4 },
  { code: "FIPV2", vaccine: "fIPV", dose: "2", ageMonths: 4 },
  { code: "PENTA3", vaccine: "Pentavalent", dose: "3", ageMonths: 6 },
  { code: "OPV3", vaccine: "OPV", dose: "3", ageMonths: 6 },
  { code: "BCG2", vaccine: "BCG", dose: "2 (if no scar)", ageMonths: 6, conditional: true },
  { code: "MMR1", vaccine: "MMR", dose: "1", ageMonths: 9 },
  { code: "LJE", vaccine: "Live JE", dose: "1", ageMonths: 12 },
  { code: "DPT", vaccine: "DPT", dose: "Booster", ageMonths: 18 },
  { code: "OPV4", vaccine: "OPV", dose: "4", ageMonths: 18 },
  { code: "MMR2", vaccine: "MMR", dose: "2", ageMonths: 36 },
  { code: "DT", vaccine: "DT", dose: "1", ageMonths: 60 },
  { code: "OPV5", vaccine: "OPV", dose: "5", ageMonths: 60 },
  { code: "HPV1", vaccine: "HPV", dose: "1", ageMonths: 120, femaleOnly: true },
  { code: "HPV2", vaccine: "HPV", dose: "2", ageMonths: 6, femaleOnly: true, afterCode: "HPV1" },
  { code: "ATD", vaccine: "aTd", dose: "1", ageMonths: 132 },
];

export const HOME_VISITS = [
  { n: 1, from: 1, to: 5 },
  { n: 2, from: 6, to: 10 },
  { n: 3, from: 14, to: 21 },
  { n: 4, from: 38, to: 46 }, // "around day 42"
] as const;

export const FEEDING_SLOTS = [
  { id: "bf2m", ageMonths: 2, fields: ["ebf"] },
  { id: "bf4m", ageMonths: 4, fields: ["ebf", "cf"] },
  { id: "bf6m", ageMonths: 6, fields: ["ebf", "cf"] },
  { id: "ff12m", ageMonths: 12, fields: ["familyFood"] },
] as const;

/** Age slots in months; which supplement is due at a slot must be configured from approved schedules. */
export const SUPPLEMENT_SLOTS = [6, 12, 18, 24, 30, 36, 42, 48, 54, 60];
export const SUPPLEMENT_TYPES = ["VITAMIN_A", "MICRONUTRIENT", "DEWORMING"] as const;
export const DENTAL_SLOTS = Array.from({ length: 13 }, (_, i) => i + 6);
