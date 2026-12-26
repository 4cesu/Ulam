# Ulam: plan

The single source of truth for this app. If code and this file disagree, this file wins.
To change a decision, edit this file first, then the code.

Status: **version 1.1.0.** Written 2026-12-26, 1.0.0 and 1.1.0 (AI) finished 2026-12-27. Build order: 6 of 8 (Ipon's utang feature is 3).

## 1. What it is

An Android meal planner that answers "what can I cook with what I have?" within a budget.

**Main loop:** say what you have → see what you can cook → plan it → send missing items to the grocery list.

**Why it is worth making:** Filipino home dishes, offline, matched to your own kitchen and budget.

## 2. Decisions

"Chosen" = the user picked it. "Proposed" = a default the user can still change.

| Topic | Decision | State |
|---|---|---|
| Name | Ulam | Chosen |
| Icon | Spoon and fork on a plate, green and cream (`design/icon.svg`) | Chosen |
| Themes | Light and true black dark, with one accent colour. Follows the phone, can be fixed in Settings | Chosen |
| Account | None. Data stays on the device | Chosen |
| Backup | Export and restore from a file | Chosen |
| Screens | All Android sizes: phones, foldables, tablets, portrait, landscape, split screen | Chosen |
| Updates | From inside the app | Chosen |
| Repo and release | Public `4cesu/Ulam`, APK on GitHub Releases | Chosen |
| Recipes | About 40 Filipino home dishes written for the app, plus the user's own | Chosen |
| Palengke link | Works alone, can import the pantry and send missing items | Chosen |
| Look | A, Plates that fill (`design/DESIGN.md`) | Chosen |
| Always free | No ads, no tracking | Proposed |
| App ID | `io.github.x4cesu.ulam`. Cannot change after the first release | Proposed |
| Android version | 8.0 (API 26) and up | Proposed |
| Language | English | Proposed |
| Licence | None, same as Ipon | Proposed |

## 3. Rules

Each rule that can be tested gets a test.

1. Common names match in Filipino and English, such as "sibuyas" and "onion".
2. Basics such as water, salt and oil can be marked as always available.
3. Unknown amounts count as "have some" and are shown that way, never as enough.
4. Costs are marked as estimates. The user's own prices replace them. No price means "unknown", never zero.
5. An avoided ingredient hides a recipe, but the app says it is not an allergy safety check.
6. Recipe text is written fresh, never copied from websites or books.
7. Built-in recipes can be hidden or copied. App updates never overwrite the user's recipes.

## 4. Features in version 1

### 4.1 What can I cook
- Pick ingredients at hand or import them from Palengke.
- Groups: ready to cook, missing 1 or 2, needs shopping. Food that expires soon ranks higher.
- Filter by budget, time, and ingredients to avoid.

### 4.2 Recipes
- Ingredients, steps, time, servings that scale, and estimated cost.
- Add, copy and edit recipes with an optional photo. Favourites.
- Cooking view with large text that keeps the screen on.

### 4.3 Week plan
- Breakfast, lunch, dinner and snack per day. Shows estimated cost against a weekly budget.
- One list of missing ingredients, sent to Palengke or shared as text.

### Extras added while building
- A random dish, and undo for every change.
- Several foods typed at once ("500 g manok, itlog"), and recipes typed as plain lines.
- "I cooked this" takes food out of the kitchen, and "I bought these" puts it in.
- The number of people is remembered for each recipe.
- Food past its date is a warning, and never a reason to suggest a dish.
- Cups and spoons are turned into market amounts. Cut food without a known weight counts as 0.6 g per ml.

### 4.8 AI helper, added in 1.1.0
- AI is off until the user adds a key, and asks only after a tap. It invents a dish from the food at home, or sorts a pasted recipe. A food the user avoids is named as a problem.
- The answer only fills in a form. Nothing is stored until the user saves it.
- Google Gemini, OpenRouter, NVIDIA NIM, OpenAI, Anthropic Claude, or another service with OpenAI's format. The first
  ready key is asked. A key at its limit rests, an expired one or one without credit is skipped until the user fixes it.
- A key goes only to the service it was saved for, over https, without redirects. It is encrypted with the Android
  Keystore, in its own file, and never in a backup or log. The code is the same as in Sabi.
- Not tested: a real answer from a service. No key was available, so the tests use a pretend one.

### 4.4 Backup and restore
- One file, `Ulam-2026-12-26.ulam`, with all data, pictures and settings. Saved with Android's file picker or shared.
- A password is optional. The app says that a forgotten password cannot be recovered.
- Restore checks the whole file first, shows its date and contents, then replaces everything or nothing.
  A safety copy of the current data is made first.
- A backup from a newer app version is refused with a message to update.
- The app suggests a backup when the last one is over 30 days old. Can be turned off.

### 4.5 In-app updates
- Checks GitHub at most once every 12 hours, and from **Check for updates** in Settings.
- Shows what changed, with **Update** and **Later**. Downloads inside the app with a progress bar.
- Before installing, checks SHA-256, app ID, higher version and same signing key. A mismatch is deleted and explained.
- Android asks the user to confirm. Data is kept. The app works normally without internet.
- Must be in the very first release, or that version can never update itself.

### 4.6 Settings and screen sizes
- Theme, people to cook for, currency sign, backup, updates, about, and **Delete all data** with confirmation.
- Phone: bottom bar. From 700 dp wide: side bar and two columns.
- Rotating, folding or resizing never loses what is being typed.

## 5. Not in version 1

Calories and diet advice, online recipes, importing from websites. Also accounts, cloud sync, ads, iOS and Play Store release.

## 6. How it is built

| Part | Choice |
|---|---|
| Language and screens | Kotlin, Jetpack Compose, Material 3 |
| Storage | Room for records, DataStore for settings |
| Backup | Versioned JSON. Password: PBKDF2-HMAC-SHA256 and AES-256-GCM, adapted from Ipon |
| Updates | GitHub Releases and PackageInstaller, adapted from Ipon |
| Tests | JUnit, Robolectric, Compose UI tests |
| Versions | Same as MedChime: Gradle 9.4.1, AGP 9.2.1, Kotlin 2.2.10, Compose BOM 2025.10.01, SDK 36 |

**Data**

| Table | Holds |
|---|---|
| `food` | what the user changed about a food: always at home, avoided, own price |
| `have` | food at home: quantity (may be unknown), unit, best-before date, from Palengke or not |
| `recipe` | the user's recipes with ingredients, steps and photo |
| `mark` | favourite, hidden and number of people, for any recipe |
| `meal` | date, meal, recipe, servings, cooked |

The app's own foods and recipes are part of the code (`domain/Foods.kt`, `domain/Starters.kt`), so updates never touch user data.

- Database upgrades use tested migrations. Never wipe data on update.
- Android's own cloud backup is off, so data does not leave the phone unnoticed.
- Backup files and anything from another app are size-limited and fully checked before use.

**Permissions:** internet (updates and the AI helper) and install updates. No notifications in version 1.

## 7. Releases and signing

- Tags like `v1.0.0`, file `Ulam-1.0.0.apk`. The version code goes up every release.
- Own signing key in a private folder outside the project, never in the repo. **If it is lost, installed
  copies can never update.** The user keeps two backups.
- The user approved publishing the repo and `v1.0.0` when the app is complete (2026-12-26).
- Commits use GitHub's private no-reply email.

## 8. Phases

Work in order. A phase is finished only when its "Done when" is true.

- [x] **Phase 0: Plan.** Name, icon and plan.
- [x] **Phase 1: Look.** Phone and tablet mock-ups, light and dark, three looks for the main screen.
      *Done when:* the user picks a look, and colours, fonts and spacing are in `design/DESIGN.md`.
- [x] **Phase 2: Setup.** Project, themes, navigation, tests, public repo with README, About text and topics.
      *Done when:* it opens on phone and tablet emulators in both themes.
- [x] **Phase 3: Matching rules, data and starter recipes.**
      *Done when:* matching, scaling and cost tests pass, and every recipe is checked for complete ingredients and steps.
- [x] **Phase 4: Cook, recipes and week plan.**
      *Done when:* a new user finds a dish from five ingredients in under a minute.
- [x] **Phase 5: Palengke link.**
      *Done when:* import and send work with both apps, and Ulam explains itself when Palengke is missing.
- [x] **Phase 6: Backup and updates.**
      *Done when:* a phone backup restores the same on a tablet, damaged files change nothing, an older
      version updates with data kept, and a wrong key or tampered file is refused.
- [x] **Phase 7: Polish and release.** Accessibility, large text, all sizes, code and security review.
      *Done when:* `v1.0.0` is on GitHub Releases with its APK, and the README has real screenshots.

Not tested yet: an update from a real older release, and a real phone.

## 9. Quality bar

- Tests before code for rules, backup and updates. At least 80% of that code covered.
- Checked on small phone, normal phone and tablet sizes, in light and dark.
- Tap targets at least 48 dp. Works at 200% text size and with TalkBack. Status never by colour alone.
- Errors in plain words. Nothing fails silently.
- No secrets or real personal data in the repo, tests or screenshots.
- One app at a time: one Gradle build and one emulator running, both stopped before the next app.

## 10. Needs the user

| When | What |
|---|---|
| Before release | Object to any "Proposed" row in section 2 |
| After release | Copy the signing key folder to two safe places, and try the app on a real phone |
