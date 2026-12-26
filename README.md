# Ulam

Answers "what can I cook with what I have?" with Filipino home dishes. *Ulam* is Filipino for the dish you eat with rice.

**[Download the latest version](https://github.com/4cesu/Ulam/releases/latest)**

<p>
  <img src="design/screenshots/cook.png" width="250" alt="Dishes as plates. Each ingredient at home fills a piece of the rim">
  <img src="design/screenshots/recipe.png" width="250" alt="A recipe with what is at home and what is missing">
  <img src="design/screenshots/week-dark.png" width="250" alt="The week plan with its cost, in the dark theme">
</p>

## What it does

**Finds a dish for your kitchen**
- Every ingredient at home fills a piece of the plate, so you see at a glance what is nearly complete
- Dishes that use food before it spoils come first
- Filter by time and cost, avoid foods, or let the dice choose
- Knows Filipino and English names: "sibuyas", "onions" and "red onion" are the same

**Recipes that work offline**
- 41 Filipino home dishes written for this app, plus your own with a photo
- Amounts for any number of people, and about what it costs
- Cooking view with large text that keeps the screen on
- "I cooked this" takes the ingredients out of your kitchen

**Plans the week**
- Breakfast, lunch, dinner and snack, against a weekly budget
- One shopping list for all planned dishes, to share as text
- Works with [Palengke](https://github.com/4cesu/Palengke): copy your pantry, and send what is missing to your grocery list

**Optional AI helper**
- Thinks of a dish for the food you have, or puts a pasted recipe into the right form
- Uses your own API key from Google Gemini, OpenRouter, NVIDIA NIM, OpenAI, Anthropic Claude or a service like them
- Add several keys: when one has run out or expired, the next one takes over
- Off until you add a key, and nothing changes until you save. Some services charge for use

**Yours only**
- No account, ads or tracking. It works without internet
- Backup file for switching devices, with an optional password

Light and dark themes, for phones, foldables and tablets.

Prices in the app are estimates in Philippine pesos. Enter your own to replace them. Avoiding a food is not an allergy
check: the app knows only the names of ingredients, so always read the labels. Make sure that meat, fish and eggs are
cooked through, whatever the recipe's time says.

The app uses the internet to check GitHub for new versions, and for the AI helper when you ask it. It then gets your wish, the
number of people, the names, amounts and dates of your food and what you avoid, or the text you pasted. Keys are encrypted and never part of a backup.

## Install and update

1. On your Android phone or tablet, open the [latest release](https://github.com/4cesu/Ulam/releases/latest)
   and download the `.apk` file.
2. Open it. Android asks you to allow installing from your browser, because Ulam is not on the Play Store.
   Google Play Protect may say it has not seen the app before. Tap **Scan app** and continue when it finds nothing.
3. Later versions install from inside the app: tap **Update** when Ulam says one is ready.

Requires Android 8.0 or newer.

## Switch to a new device

On the old device: **More**, **Back up now**. Move the file to the new device, install Ulam there and
choose **I have a backup**. A forgotten backup password cannot be recovered.

## Built with

Kotlin, Jetpack Compose, Material 3, Room and OkHttp. See [plan.md](plan.md) for the full design.

## Build it yourself

Needs JDK 21 and the Android SDK.

```
./gradlew testDebugUnitTest assembleDebug
```
