import {
  BabyIcon,
  CalendarDotsIcon,
  ChartLineUpIcon,
  ClipboardTextIcon,
  FirstAidKitIcon,
  HeartbeatIcon,
  HouseLineIcon,
  IdentificationCardIcon,
  ShieldCheckIcon,
  StethoscopeIcon,
  SyringeIcon,
  UsersThreeIcon,
  type Icon,
} from "@phosphor-icons/react";

export const sections = [
  ["overview", "Overview"],
  ["care-portals", "Care Portals"],
  ["chdr-growth", "CHDR & Growth"],
  ["faq", "FAQ"],
] as const;

type PreviewRow = { icon: Icon; label: string; description: string; state: string; tone: string };

type PortalPreview = {
  id: string;
  label: string;
  icon: Icon;
  heading: string;
  description: string;
  capabilities: string[];
  workspace: string;
  focus: string;
  detail: string;
  rows: PreviewRow[];
};

export const portalPreviews: PortalPreview[] = [
  {
    id: "mother",
    label: "Mother / Patient",
    icon: BabyIcon,
    heading: "Your care, in one place.",
    description:
      "Follow your pregnancy, see what’s coming up at the clinic, and keep your child’s health record close.",
    capabilities: ["Pregnancy timeline", "Visits and medicines", "Read-only Family CHDR"],
    workspace: "Mother portal",
    focus: "Pregnancy journey",
    detail: "Week 28 · Third trimester",
    rows: [
      {
        icon: CalendarDotsIcon,
        label: "Antenatal clinic",
        description: "Next visit · Tuesday, 9:30 AM",
        state: "Scheduled",
        tone: "rose",
      },
      {
        icon: ClipboardTextIcon,
        label: "Family CHDR",
        description: "Growth and visits in one record",
        state: "Read-only",
        tone: "sage",
      },
    ],
  },
  {
    id: "clinical",
    label: "Doctor / Nurse",
    icon: StethoscopeIcon,
    heading: "A clearer clinical picture.",
    description:
      "Open a patient’s longitudinal record and review pregnancy observations, follow-ups, and triage in context.",
    capabilities: [
      "Patient registry",
      "Longitudinal maternal profile",
      "Triage and scoped FHIR export",
    ],
    workspace: "Clinical portal",
    focus: "Maternal profile",
    detail: "Pregnancy, observations and follow-up",
    rows: [
      {
        icon: HeartbeatIcon,
        label: "Antenatal observations",
        description: "Latest visit · Clinical history",
        state: "Recorded",
        tone: "sage",
      },
      {
        icon: FirstAidKitIcon,
        label: "Follow-up review",
        description: "Care-team triage",
        state: "To review",
        tone: "amber",
      },
    ],
  },
  {
    id: "midwife",
    label: "Midwife / PHM",
    icon: FirstAidKitIcon,
    heading: "Continuity beyond the clinic.",
    description:
      "Record child growth, vaccinations, screenings, and home visits, and keep family follow-ups connected.",
    capabilities: [
      "Child registration and CHDR",
      "Growth and vaccination history",
      "Corrections with audit history",
    ],
    workspace: "PHM worklist",
    focus: "Child health record",
    detail: "Age 24 months · CHDR",
    rows: [
      {
        icon: ChartLineUpIcon,
        label: "Growth measurement",
        description: "Growth history updated",
        state: "Recorded",
        tone: "sage",
      },
      {
        icon: HouseLineIcon,
        label: "Home visit",
        description: "Care-team follow-up",
        state: "Planned",
        tone: "rose",
      },
    ],
  },
  {
    id: "admin",
    label: "Admin",
    icon: ShieldCheckIcon,
    heading: "Oversee access and activity.",
    description:
      "Manage roles and clinic assignments, check service health, and review the activity trail.",
    capabilities: [
      "Accounts and role assignments",
      "Clinic and service overview",
      "Read-only audit log",
    ],
    workspace: "Admin portal",
    focus: "Platform overview",
    detail: "Clinic access and platform activity",
    rows: [
      {
        icon: IdentificationCardIcon,
        label: "Clinic assignments",
        description: "Manage accounts and roles",
        state: "Active",
        tone: "sage",
      },
      {
        icon: ClipboardTextIcon,
        label: "Audit history",
        description: "Review account and record events",
        state: "Read-only",
        tone: "rose",
      },
    ],
  },
];

export const milestones = [
  {
    label: "Pregnancy",
    title: "Follow each trimester.",
    description:
      "Keep appointments, observations and medicines linked across the pregnancy journey.",
    icon: HeartbeatIcon,
  },
  {
    label: "Birth & newborn",
    title: "Carry care through birth.",
    description:
      "Link birth and newborn records with delivery details, home visits and early follow-ups.",
    icon: BabyIcon,
  },
  {
    label: "0–24 months",
    title: "Make early milestones visible.",
    description:
      "Track growth measurements, vaccinations, feeding and screening in the child’s timeline.",
    icon: SyringeIcon,
  },
  {
    label: "24–60 months",
    title: "Keep the record growing.",
    description:
      "Review development, follow-ups and care history with the same record through age five.",
    icon: ChartLineUpIcon,
  },
] as const;

export const chdrCapabilities = [
  {
    icon: ChartLineUpIcon,
    title: "Growth history",
    description: "See measurements by visit and review changes against a reference chart.",
  },
  {
    icon: SyringeIcon,
    title: "Vaccination records",
    description: "Check the vaccine doses documented by the care team.",
  },
  {
    icon: ClipboardTextIcon,
    title: "Screening & development",
    description: "Find assessment entries and documented follow-ups in the child’s record.",
  },
] as const;

export const languages = {
  en: {
    name: "English",
    title: "Family CHDR",
    description: "Read your child’s growth and visit history.",
    entry: "Latest growth entry",
    detail: "24 months",
  },
  si: {
    name: "සිංහල",
    title: "පවුලේ ළමා සෞඛ්‍ය සටහන",
    description: "ඔබේ දරුවාගේ වර්ධනය සහ සායන පැමිණීම් බලන්න.",
    entry: "නවතම වර්ධන සටහන",
    detail: "මාස 24",
  },
  ta: {
    name: "தமிழ்",
    title: "குடும்ப குழந்தை சுகாதாரப் பதிவு",
    description: "உங்கள் குழந்தையின் வளர்ச்சி மற்றும் வருகைப் பதிவுகளைப் பாருங்கள்.",
    entry: "சமீபத்திய வளர்ச்சிப் பதிவு",
    detail: "24 மாதங்கள்",
  },
} as const;

export type Language = keyof typeof languages;
export const languageKeys: Language[] = ["en", "si", "ta"];

export const trust = [
  {
    icon: ShieldCheckIcon,
    title: "Role-based access",
    description:
      "People sign in to the workspace assigned to their role. Families can read their linked child’s record.",
  },
  {
    icon: ClipboardTextIcon,
    title: "Traceable changes",
    description:
      "Record corrections retain previous values and a reason. Administrators can review access and account activity.",
  },
  {
    icon: UsersThreeIcon,
    title: "Clinic-scoped workspaces",
    description:
      "Clinic assignments scope staff access, so teams can work across sites with separate caseloads.",
  },
] as const;

export const questions = [
  [
    "Who can use Adhya?",
    "Adhya has separate workspaces for mothers and caregivers, doctors and nurses, midwives or PHMs, and health administrators.",
  ],
  [
    "What is a CHDR?",
    "The Child Health Development Record brings together a child’s growth measurements, vaccinations, screening results, and visits from birth to 60 months.",
  ],
  [
    "Which languages are available to families?",
    "The read-only Family CHDR has English, Sinhala, and Tamil views. Try the language preview on this page to see a sample record.",
  ],
  [
    "What does a growth review flag mean?",
    "Growth and trajectory indicators are advisory flags for care-team review. A qualified clinician makes any diagnosis.",
  ],
  [
    "How do I get access?",
    "Ask your clinic or platform administrator to provision an account. Then sign in with the credentials they provide.",
  ],
] as const;

export const walkthroughSteps = [
  {
    icon: HeartbeatIcon,
    title: "Follow a pregnancy",
    text: "The care team keeps visits, observations and medicines linked in the maternal record.",
  },
  {
    icon: BabyIcon,
    title: "Build a child health record",
    text: "The midwife records growth, vaccinations and home visits in the CHDR from birth to age five.",
  },
  {
    icon: ClipboardTextIcon,
    title: "Share the record with the family",
    text: "A linked family account can read the child’s record in English, Sinhala or Tamil.",
  },
] as const;
