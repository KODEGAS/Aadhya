import { Adhya } from "@/ui/adhya";
import { routeExists } from "@/ui/navigation";
import { notFound } from "next/navigation";

export default async function Page({ params }: { params: Promise<{ view?: string[] }> }) {
  const { view = [] } = await params;
  if (!routeExists(view)) notFound();
  return <Adhya path={view} />;
}
