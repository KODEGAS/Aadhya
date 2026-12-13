import { ScreenState } from "@/ui/components";

export default function Loading() {
  return (
    <main className="route-fallback">
      <ScreenState state="loading" />
    </main>
  );
}
