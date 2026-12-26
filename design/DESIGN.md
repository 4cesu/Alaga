# Alaga design: Wear bars

Approved 2026-12-26 (look B in `mockups/looks.html`). Icon: `icon.svg`.

**Idea:** Each task is a bar that fills as care gets closer. A full bar turns red and says how late it is. Everything else stays quiet: plain rows and thin lines, no cards inside cards.

## Colours

| Role | Light | Dark |
|---|---|---|
| Background | `#FFFFFF` | `#000000` |
| Panels and bars | `#FFF4CF` | `#141C27` |
| Text | `#14273F` | `#F2F5FA` |
| Quiet text | `#53637A` | `#A6B3C4` |
| Lines | `#DCE1E8` | `#2A3645` |
| Main | `#1D3557` | `#FFC73A` |
| On main | `#FFFFFF` | `#1A1400` |
| Highlight | `#FFC73A` | `#FFC73A` |
| Urgent or error | `#B3261E` | `#FF9D94` |

Colour never carries meaning alone. A word, sign or shape always says the same thing.

## Type

Figtree, bundled in the app (Open Font License). Digits line up in columns.
Screen title 26 / 800. Section title 17 / 700. Body 16 / 400, names 650. Small 14 / 400.

## Spacing and shape

Screen edge 20 on phones, 36 on tablets. Rows at least 58 high. Tap targets at least 48.
Corners: buttons 12, add button 18.

## Layout

- Phone: bottom bar with four places, add button bottom right.
- From 700 dp wide: side bar and two columns. Tablet: things on the left, their bars and history on the right.
- Short landscape screens scroll as one page. Nothing is pinned over the content except the bars.
