# Ulam design: Plates that fill

Approved 2026-12-26 (look A in `mockups/looks.html`). Icon: `icon.svg`.

**Idea:** Each dish is a plate. Every ingredient at hand fills one piece of its rim, with the count in the middle. Everything else stays quiet: plain rows and thin lines, no cards inside cards.

## Colours

| Role | Light | Dark |
|---|---|---|
| Background | `#FFF9E8` | `#000000` |
| Panels and bars | `#FFFFFF` | `#0F1B16` |
| Text | `#123B2D` | `#F4F7EC` |
| Quiet text | `#54705F` | `#A5BAAC` |
| Lines | `#DDE0C5` | `#273A31` |
| Main | `#1F6B52` | `#7FD3B0` |
| On main | `#FFFFFF` | `#04291C` |
| Highlight | `#E2572B` | `#FF8F66` |
| Urgent or error | `#A8330F` | `#FFA585` |

Colour never carries meaning alone. A word, sign or shape always says the same thing.

## Type

Gabarito, bundled in the app (Open Font License). Digits line up in columns.
Screen title 26 / 800. Section title 17 / 700. Body 16 / 400, names 650. Small 14 / 400.

## Spacing and shape

Screen edge 20 on phones, 36 on tablets. Rows at least 58 high. Tap targets at least 48.
Corners: buttons 12, add button 18.

## Layout

- Phone: bottom bar with four places, add button bottom right.
- From 700 dp wide: side bar and two columns. Tablet: dishes on the left, the chosen recipe on the right.
- Short landscape screens scroll as one page. Nothing is pinned over the content except the bars.
