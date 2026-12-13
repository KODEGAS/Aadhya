# Adhya Web

Frontend for the Adhya maternal and child health platform.

The redesigned frontend uses Next.js App Router, React 19, Tailwind CSS v4, Phosphor icons, and Recharts. See [DESIGN.md](../../DESIGN.md) for typography, palette, and interaction rules.

The Next.js UI uses synthetic data and demo accounts. The [integrated demo](../../docs/development/integrated-demo.md) saves CHDR records through the API and shares authorized records across browser sessions.

## Run locally

```sh
cd apps/web
npm ci
npm run dev
```

Start the dependencies in the [integrated demo run guide](../../docs/development/integrated-demo.md) before opening `http://127.0.0.1:3000`. Use the role switcher in the header to open a demo account. The **Preview states** menu demonstrates loading, empty, and error states.

## Pages

| Route | Page |
| --- | --- |
| `/` or `/mother` | Mother dashboard, pregnancy timeline, appointments, medicines and linked child records |
| `/clinical` | Clinical dashboard, patient registry, pregnancy workspaces, alerts, clinics and reports |
| `/midwife` | Child registry, growth charts, vaccinations, assessments, follow-ups and reports |
| `/admin` | Administration dashboard, users and audit logs |

To try the shared child record, select **Family CHDR** in the mother portal. When registering a synthetic child as the midwife, select **Share with the demo mother account** to add it to that view.

See the [companion import notes](../../docs/architecture/companion/README.md) for source and backend planning documents.

## Scripts

| Command          | What it does                     |
| ---------------- | -------------------------------- |
| `npm run dev`    | Start the Next.js dev server     |
| `npm run build`  | Build the Next.js frontend       |
| `npm run typecheck:ui` | Check types for Next.js UI |
| `npm run dev:legacy` | Start the companion Vite demo |
| `npm run build:legacy` | Build the companion Vite demo |
| `npm run lint`   | ESLint (includes Prettier rules) |
| `npm run format` | Format all files with Prettier   |
| `npm run test`   | Run Vitest                       |

## Conventions

- Next.js entry points and CSS live in `src/app`. Portal views and shared UI live in `src/ui`. Custom assets live in `public/assets`.
- The companion Vite routes still live in `src/routes`. Run `npm run build:legacy` to regenerate `src/routeTree.gen.ts` when those routes change.
- Use synthetic data only. Never add real patient data.
