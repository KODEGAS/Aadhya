import Link from "next/link";
import { Card, Empty } from "@/ui/components";

export default function NotFound() {
  return (
    <main className="route-fallback">
      <Card>
        <Empty
          title="This page couldn’t be found"
          action={
            <Link className="button primary" href="/">
              Return to Adhya
            </Link>
          }
        />
      </Card>
    </main>
  );
}
