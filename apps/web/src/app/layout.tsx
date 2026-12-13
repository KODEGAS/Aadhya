import type { Metadata } from "next";
import "@fontsource-variable/dm-sans";
import "@fontsource/instrument-serif/400.css";
import "@fontsource/instrument-serif/400-italic.css";
import "@fontsource-variable/noto-sans-sinhala";
import "@fontsource-variable/noto-sans-tamil";
import "./adhya.css";
import { DemoProvider } from "@/ui/demo";

export const metadata: Metadata = {
  metadataBase: new URL(process.env["NEXT_PUBLIC_SITE_URL"] || "http://localhost:3000"),
  title: "Adhya — Maternal & child health",
  description:
    "Maternal care and the Child Health Development Record, from pregnancy through 60 months.",
  icons: {
    icon: "/favicon.ico",
    apple: "/assets/aadhya-mark.png",
  },
  openGraph: {
    images: [
      {
        url: "/assets/aadhya-social.jpg",
        width: 1200,
        height: 630,
        alt: "Aadhya mother and baby emblem",
      },
    ],
  },
  twitter: { card: "summary_large_image", images: ["/assets/aadhya-social.jpg"] },
};

export default function Layout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en">
      <body>
        <DemoProvider>{children}</DemoProvider>
      </body>
    </html>
  );
}
