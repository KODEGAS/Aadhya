# Adhya UI design

Adhya supports maternal care and the Child Health Development Record from birth to 60 months. The four portals share a navigation rail, a compact role switcher, and consistent patterns for summaries, tables, and record details.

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
- Show specific empty messages when filters return no rows. **Preview states** exposes loading, empty, and error states per view, with a retry action that restores fixtures.
- Use Phosphor icons with a consistent weight for actions and duotone for summary tiles. Use the custom illustrations in `apps/web/public/assets/` for maternal care, roles, and empty records.
- Use the supplied transparent Aadhya logo in the navigation rail and its emblem in compact spaces such as the mobile header and browser tab. Use the supplied logo with its light background for social link previews.
