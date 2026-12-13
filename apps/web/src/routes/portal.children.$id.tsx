import { createFileRoute, notFound } from "@tanstack/react-router";
import { format, parseISO } from "date-fns";
import { PageHeader } from "@/components/layout/app-shell";
import { ChildHealth } from "@/components/clinical/child-health";
import { ChdrChildSummary } from "@/components/portal/chdr-child-summary";
import { getChild } from "@/lib/demo/fixtures";
import { DEMO_MOTHER_ACCOUNT_ID, getDB, isLinkedToDemoMother } from "@/lib/chdr/store";

export const Route = createFileRoute("/portal/children/$id")({
  ssr: false,
  loader: ({ params }) => {
    const chdrChild = getDB().children.find((c) => c.id === params.id);
    if (chdrChild && isLinkedToDemoMother(chdrChild)) {
      return { source: "chdr" as const, child: chdrChild };
    }
    const demoChild = getChild(params.id);
    if (!demoChild || demoChild.motherId !== DEMO_MOTHER_ACCOUNT_ID) throw notFound();
    return { source: "demo" as const, child: demoChild };
  },
  head: ({ loaderData }) => ({
    meta: [
      { title: `${loaderData?.child.name ?? "Child"} — Adhya` },
      { name: "description", content: "Growth, vaccinations and development for your child." },
      { property: "og:title", content: `${loaderData?.child.name ?? "Child"} — Adhya` },
      { property: "og:description", content: "Child growth and vaccination record." },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary" },
    ],
  }),
  component: ChildPage,
});

function ChildPage() {
  const data = Route.useLoaderData();
  if (data.source === "chdr") {
    const child = data.child;
    return (
      <>
        <PageHeader
          title={child.name}
          subtitle={`Born ${format(parseISO(child.dob), "d MMMM yyyy")} · ${child.sex === "F" ? "Girl" : "Boy"} · CHDR ${child.regNo}`}
        />
        <ChdrChildSummary childId={child.id} />
      </>
    );
  }
  const child = data.child;
  return (
    <>
      <PageHeader
        title={child.name}
        subtitle={`Born ${format(parseISO(child.dob), "d MMMM yyyy")} · ${child.sex === "F" ? "Girl" : "Boy"}`}
      />
      <ChildHealth child={child} />
    </>
  );
}
