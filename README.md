# VyapaarVoice

VyapaarVoice is a native Android bookkeeping prototype for small Indian shopkeepers. It records sales,
expenses, credit (udhar) and payments for customers and suppliers, tracks stock, and lets the shopkeeper
speak a transaction in Hindi, English, Gujarati or Marathi instead of typing it. All data is stored on the
device in SQLite. No cloud service, paid API or third-party library is used.

Java + XML only (no Kotlin, no Compose, no AndroidX or other dependencies). `minSdk 24`, `targetSdk 34`.

## Features implemented

- **Dashboard**: today's sales, today's expenses, total customer outstanding, today's transaction count,
  recent transactions, low-stock alerts, quick actions (cash sale, credit sale, payment received, expense)
  and the voice button. Every figure is calculated from the database each time the screen is shown.
- **Customers**: add, edit, delete, search, details screen, full transaction history, outstanding balance.
- **Transactions**: cash sale, credit sale, customer payment, expense, supplier purchase (on credit) and
  supplier payment. History with filters by type and by period (all time, today, last 7 days, this month).
  Tap a row for details and to delete it.
- **Voice bookkeeping** (Hindi `hi-IN`, English `en-IN`, Gujarati `gu-IN`, Marathi `mr-IN`) using Android's
  `SpeechRecognizer`, with a rule-based Java parser (`VoiceParser`). Flow: tap mic, microphone permission is
  requested if needed, speech is recognised, the transcript is shown and is editable, details are extracted,
  an editable preview form opens, a final "Save this transaction?" confirmation is shown, then the transaction
  is saved and the screens refresh. **A voice transaction is never saved without that confirmation.** If speech
  recognition is unavailable or fails, the user can type the sentence or choose "Enter manually".
- **Inventory**: products with quantity, unit, buy price, sell price, low-stock threshold; add, edit, delete, search.
- **Suppliers** (More tab): add, edit, delete, search, record purchases on credit and payments. Supplier
  balances (what you owe) are kept separate from customer balances (what you are owed).
- **Reports** (More tab): sales, expenses, payments, customer outstanding, supplier outstanding and a simple
  summary for a chosen period. Sales are shown as **revenue**. Profit is **not** calculated because the app does
  not record the cost of goods sold; the "net cash movement" line only adds money actually received and paid.

### Database

`SQLiteOpenHelper` (`Db.java`), tables `customers`, `suppliers`, `products`, `transactions`.
Money is stored as integer paise. Balances are never stored; they are always computed from transactions:

- customer balance = credit sales - customer payments
- supplier balance = purchases on credit - supplier payments

Duplicate saves are prevented by a unique `ref` token created when each entry form is opened, plus a
single-save guard in the form. Upgrades go through `onUpgrade` and are additive (no tables are dropped).
Deleting a customer or supplier keeps their transactions (with the name saved on each row).

## Requirements

- Android Studio (current stable release; Hedgehog or newer recommended) with JDK 17 (bundled JBR is fine).
- Android SDK Platform 34 (Android Studio offers to install it during sync).
- Internet access on first sync to download Gradle 8.9 and the Android Gradle Plugin 8.5.2.
- A device or emulator running Android 7.0 (API 24) or newer.

## Open and run

1. Extract `VyapaarVoice_Android_Project.zip`. You get a folder named `VyapaarVoice`.
2. Android Studio: **File > Open**, select the `VyapaarVoice` folder (the one containing `settings.gradle`).
3. Wait for **Gradle Sync** to finish (progress bar at the bottom; the first run downloads Gradle and plugins
   and can take several minutes). Accept any prompt to install SDK Platform 34.
4. **Emulator**: Tools > Device Manager > create a device with a Google Play system image (API 34 recommended),
   start it, select it in the toolbar and press Run. For voice, enable the host microphone in the emulator's
   extended controls (Microphone) and make sure the Google app / speech services are present and up to date.
5. **Physical device**: enable Developer options and USB debugging, connect by USB, accept the debugging
   prompt, select the device in the toolbar and press Run.

## Build a debug APK

- Android Studio: **Build > Build Bundle(s) / APK(s) > Build APK(s)**, or
- Command line, from the project folder: `./gradlew assembleDebug` (Windows: `gradlew.bat assembleDebug`).

APK output path: `app/build/outputs/apk/debug/app-debug.apk`

## Voice examples

| You say | Result |
|---|---|
| Rahul ne 350 rupaye ka saman udhar liya | Credit sale, Rahul, 350 |
| Rahul paid 500 rupees | Payment received, Rahul, 500 |
| Aaj 200 rupaye kharcha hua | Expense, 200 |
| 1000 rupaye ki cash sale hui | Cash sale, 1000 |

### How the voice parser decides (no guessing)

`VoiceParser` is deliberately conservative. It pre-fills an editable preview and **never invents data**:

- Every number is classified separately as a **rupee amount** (next to "rupees/rupaye/Rs/₹", after "worth/for/total",
  or with hazar/thousand/lakh), a **quantity** (followed by a unit and/or an item: "5 salt packets", "2 kilo chini")
  or an **unclear bare number**. A quantity is never used as the amount, so "Rahul bought 5 salt packets" is
  5 packet of salt, not Rs 5.
- The **type is never defaulted**. Words like bought / sold / paid / gave / received are only evidence. The type is
  decided from the verb *together with* the customer or supplier, cash/credit words, and whether a money amount or
  only goods were mentioned. If that is not enough, the preview opens with "Choose type" selected and explains
  what is unclear (for example "Is this a cash sale or a credit sale?").
- **No amount is fabricated.** A total is filled in only from a spoken money amount, or from quantity x a real
  unit price: a spoken price ("at 20 rupees each") or the sell price of a matching inventory product (same unit,
  price above zero). Otherwise the amount stays empty and the preview says so. A bare number is used as the amount
  only when the type is clear (for example "Rahul paid 500").
- The item and quantity are put in the note (for example `5 packet salt`).

| You say | Preview |
|---|---|
| Rahul ne 350 rupaye ka saman udhar liya | Credit sale, Rahul, Rs 350 |
| Rahul paid 500 rupees | Payment received, Rahul, Rs 500 |
| Aaj 200 rupaye kharcha hua | Expense, Rs 200 |
| 1000 rupaye ki cash sale hui | Cash sale, Rs 1,000 |
| Rahul bought 5 salt packets | Type: choose. Amount: empty. Note: `5 packet salt` (asks for the price) |
| Rahul bought 5 salt packets (salt is Rs 20 per packet in Inventory) | Type: choose. Amount Rs 100 (5 x Rs 20, flagged for checking) |
| Rahul took salt worth 250 on credit | Credit sale, Rahul, Rs 250, note `salt` |
| Sold salt for 100 rupees cash | Cash sale, Rs 100, note `salt` |
| I spent 50 rupees on tea | Expense, Rs 50, note `tea` |

## Known limitations

- **Not built or run by the author's environment.** See "What has been tested" below.
- The parser is rule-based, not a language model. Unusual phrasings leave fields empty (by design) and the
  preview asks you to fill them in. Spoken number words ("teen sau") are not converted unless the recogniser
  returns digits. Only the first item of a multi-item sentence is filled. Gujarati and Marathi coverage is a small
  keyword list. Name detection relies on sentence structure (for example "Rahul ne ...", "Rahul paid ...", "from Rahul")
  or on names already saved in Customers/Suppliers.
- A sentence with a bare number and an unclear type (for example "Rahul ko 500 udhar diye") leaves the amount empty.
- Speech recognition quality and language availability depend on the device's speech service. Some
  languages need a network connection or an offline language pack. The app does not bundle any speech model.
- Inventory is not linked to sales: selling or buying does not change stock automatically. Edit the product to
  update quantity. Transactions have a single amount, with no item lines.
- No editing of an existing transaction (delete and re-enter). No backup/export, no multi-user, no GST, no
  authentication, no printing or sharing of statements, no reminders to customers.
- Customer "advance" (paid more than owed) is shown as Advance and is not netted against other customers.
- Names are matched case-insensitively and must be unique within customers and within suppliers.
- Bottom navigation is custom-built (framework views only), not the Material component, to avoid dependencies.
- English-only interface text.

## What has actually been tested

Tested in the build environment (a Linux container without the Android SDK):

- `VoiceParser`, `Fmt` and `TxnType` (pure Java) were compiled with `javac` and run on the JVM: 79 checks
  pass, including the four original example sentences, the quantity-versus-money cases ("Rahul bought 5 salt
  packets", "Sold salt for 100 rupees cash", "Rahul took salt worth 250 on credit", "Rahul paid 200 rupees",
  "I spent 50 rupees on tea"), ambiguous input that must stay undecided, inventory-price totals, Hindi
  (Devanagari), Gujarati, Marathi, supplier sentences, amount multipliers, Indian digit grouping and invalid input.
  Run them yourself:
  ```
  javac -encoding UTF-8 -d out app/src/main/java/com/vyapaarvoice/app/{TxnType,Fmt,VoiceParser}.java tests/ParserTest.java
  java -Dfile.encoding=UTF-8 -cp out com.vyapaarvoice.app.ParserTest
  ```
  The parser tests are the only part exercised by an automated test; the editor/preview screens that display the
  parser's result (type placeholder, issue list) were not run on a device.
- The `CREATE TABLE` statements and balance queries from `Db.java` were run against SQLite (Python `sqlite3`):
  balances for customers and suppliers, separation of the two, duplicate-ref rejection, zero-amount rejection,
  unique names, and delete-keeps-history behaviour (`python3 tests/sql_schema_check.py`).
- All XML files are well-formed and every `R.id`, `R.string`, `R.color`, `R.drawable`, `R.layout` and `@style`
  reference resolves to a defined resource (scripted check). `javac` reports no syntax errors in the Android classes.

**Not tested** (the environment has no Android SDK and cannot download one):

- The Gradle build, Android compilation of the Activity/UI classes, and APK generation. Compile errors in
  Android-dependent classes are therefore possible; if Android Studio reports one, it is a mistake in the source
  and should be small to fix.
- Anything on an emulator or device: screen appearance, navigation, dialogs, SQLite on Android, the
  `SpeechRecognizer` in any language, runtime permission flow.
