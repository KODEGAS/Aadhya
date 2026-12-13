"use client";

import { ScreenState } from "@/ui/components";

export default function RouteError({ reset }: { reset: () => void }) {
  return (
    <main className="route-fallback">
      <ScreenState state="error" onRetry={reset} />
    </main>
  );
}
