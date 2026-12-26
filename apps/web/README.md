# Adhya Web

Frontend for the Adhya maternal and child health platform.

The redesigned frontend uses Next.js App Router, React 19, Tailwind CSS v4, Phosphor icons, and Recharts. See [DESIGN.md](../../DESIGN.md) for typography, palette, and interaction rules.

The Next.js UI requires a provisioned account and opens the portal assigned by IAM. The [local workspace guide](../../docs/development/local-workspace.md) covers startup, account provisioning, and verification with synthetic records.

## Run locally

```sh
cd apps/web
npm ci
npm run dev
```

Use the workspace launcher to configure and start the authenticated services before opening `http://127.0.0.1:3000/login`.

The same-origin gateway uses the server-side `ADHYA_IAM_URL`,
`ADHYA_CLINICAL_URL`, and `ADHYA_CARE_OPS_URL` settings. The local workspace
launcher and root Compose file configure them. A separate loopback preview can
be enabled on the development server.

## Pages

| Route | Page |
| --- | --- |
| `/` | Public landing page, portal and language previews, and onboarding walkthrough |
| `/login` | Sign in to the workspace assigned to your account |
| `/mother` | Mother dashboard, pregnancy timeline, appointments, medicines and linked child records |
| `/clinical` | Clinical dashboard, patient registry, pregnancy workspaces, alerts, clinics and reports |
| `/midwife` | Child registry, growth charts, vaccinations, assessments, follow-ups and reports |
| `/admin` | Administration dashboard, users and audit logs |

To try the shared child record with synthetic data, link it to the mother's registered record in the Midwife portal. Provision the Mother account with the same clinic and maternal OPD number in Admin. The account holder can then open **Family CHDR**.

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
