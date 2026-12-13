import type { Metadata } from "next";
import { Landing } from "@/ui/landing/landing";
import "@/ui/landing/landing.css";

export const metadata: Metadata = {
  title: "Adhya | Care that grows with your family",
  description:
    "Explore Adhya’s four care portals and the Child Health Development Record, from pregnancy through age five.",
};

export default function Home() {
  return <Landing />;
}
