# Adhya UI design

Adhya supports maternal care and the Child Health Development Record from birth to 60 months. The four portals share a navigation rail, a compact account menu, and consistent patterns for summaries, tables, and record details. Sign-in opens the workspace assigned to the account.

## Palette

| Token | Value | Use |
| --- | --- | --- |
| Canvas | `#FCF8FA` | Blush-white application background |
| Paper | `#FFFFFF` | Navigation, filters, and working surfaces |
| Petal | `#FFF5F8` | Secondary panels and control backgrounds |
| Rose wash | `#F9E8EF` | Selected navigation and hover highlights |
| Berry | `#9C3C60` | Primary actions and active controls |
| Plum ink | `#34242E` | Headings and reading text |
| Muted ink | `#6F5B66` | Secondary copy and metadata |
| Border | `#EADDE4` | Card edges and separators |
| Normal | `#28583E` on `#E3F1E8` | Routine or completed |
| Monitoring | `#76510E` on `#FBEFD5` | Follow-up or pending review |
| High risk and overdue | `#992D46` on `#FDE6EB` | Explicit priority or missed deadline |

Badges always include a text label. Growth and trajectory indicators are advisory flags for review and carry no diagnostic meaning.

## Layout and typography

- Instrument Serif gives page titles and the pregnancy summary a distinctive voice. DM Sans handles navigation, reading text, filters, and data. Noto Sans Sinhala and Tamil support the Family CHDR language choices.
- Present the current task at the top. Place summary cards next, followed by the relevant record, chart, or table. Keep illustration detail away from dense data and actions.
- At narrow widths, open navigation from the header, stack the content columns, and allow wide tables and tabs to scroll inside their panels.

## Interaction

- Keep hover and focus changes around 140–180 ms. Respect reduced-motion preferences and use visible keyboard focus.
- Use labeled drawer dialogs for record corrections, FHIR previews, audit previews, and account edits. Preserve the source view and return focus to the trigger on dismissal.
- Show specific empty messages when filters return no rows. Keep loading, service errors, and retry actions tied to the current workspace request.
- Use Phosphor icons with a consistent weight for actions and duotone for summary tiles. Use the custom illustrations in `apps/web/public/assets/` for maternal care, roles, and empty records.
- Use the supplied transparent Aadhya logo in the navigation rail and its emblem in compact spaces such as the mobile header and browser tab. Use the supplied logo with its light background for social link previews.

## Public landing page

- Use a blush off-white page, white reading surfaces, petal-pink feature panels, and fine rose borders. Use berry for primary actions and plum for reading text. Use sage and warm amber with visible text for care milestones and review states.
- Lead with the maternal illustration and a single Get started path to sign-in. Follow with the four care portals, the pregnancy-to-age-five journey, the English, Sinhala, and Tamil Family CHDR preview, privacy and access information, and onboarding questions.
- Use the custom landing illustrations and role portraits in `apps/web/public/assets/`. Keep explanatory labels and controls in the HTML so they resize and remain accessible.
- Use short opacity and position transitions for initial entry, tab changes, and the walkthrough. Reveal sections once as they enter view. Preserve all content and controls when reduced motion is enabled.
- Provide keyboard navigation for portal and milestone tabs, labeled loading and error examples, and a walkthrough dialog that closes with Escape. Use bundled English, Sinhala, and Tamil copy for the page language selector. Keep the Family CHDR sample's language control independent.
