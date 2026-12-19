import { expect, it } from "vitest";
import {
  chdrCapabilities,
  milestones,
  portalPreviews,
  questions,
  sections,
  trust,
  walkthroughSteps,
} from "@/ui/landing/content";
import { landingText } from "@/ui/landing/translations";

it("has static Sinhala and Tamil copy for each landing section and example", () => {
  const messages = [
    ...sections.map(([, label]) => label),
    ...portalPreviews.flatMap((portal) => [
      portal.label,
      portal.heading,
      portal.description,
      portal.workspace,
      portal.focus,
      portal.detail,
      ...portal.capabilities,
      ...portal.rows.flatMap((row) => [row.label, row.description, row.state]),
    ]),
    ...milestones.flatMap((item) => [item.label, item.title, item.description]),
    ...[...chdrCapabilities, ...trust].flatMap((item) => [item.title, item.description]),
    ...questions.flat(),
    ...walkthroughSteps.flatMap((step) => [step.title, step.text]),
  ];
  for (const message of messages) {
    expect(landingText("en", message)).toBe(message);
    expect(landingText("si", message), message).toMatch(/[\u0D80-\u0DFF]/);
    expect(landingText("ta", message), message).toMatch(/[\u0B80-\u0BFF]/);
  }
});
