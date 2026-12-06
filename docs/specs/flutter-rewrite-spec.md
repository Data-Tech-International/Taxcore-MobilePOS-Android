# TaxCore POS Flutter rewrite specification

| | |
|---|---|
| Status | Draft for review |
| Date | 2026-12-05 |
| Source of truth for app behaviour | Android app, branch `release/4.0.0`, working tree of 2026-12-05 |
| Source of truth for the wire protocol | TaxCore help, "POS to SDC Protocol" and its child articles, read on 2026-12-05 at `https://tap.sandbox.taxcore.online/help/view/10567463/POS-to-SDC-Protocol/en-US` |
| Targets | Android, iOS, Windows, macOS, Linux |

## 1. Purpose

The Android app is a fiscal POS client for TaxCore. It builds invoices from a local catalog, sends them to a V-SDC (remote, mutual TLS) or an E-SDC (local network) for signing, stores the signed journal, and prints or shares the receipt.

The rewrite replaces it with one Flutter codebase. The goals are listed in priority order.

1. One codebase that builds mobile and desktop apps.
2. Layers with one responsibility each, so a change to the protocol, the database or a screen touches one layer.
3. Small widgets with a clear hierarchy, so a screen is a composition and holds no business logic.
4. A redesigned SQLite schema on Drift, with typed columns, keys, relations and indexes.
5. The same visual design and the same user flows as the Android app.
6. Conformance with the published POS to SDC protocol, v3 and v4. Where the Android app and the protocol documentation differ, the documentation wins. Section 7.9 lists each difference.

### 1.1 Non-goals

- New POS features. Discounts, editable prices on the invoice, split payments and a cashier picker on the invoice screen do not exist today and stay out.
- A dark theme. The Android app has none. The token structure in section 9 allows one later.
- A web build. Mutual TLS with a client certificate, cleartext calls to a LAN device and native printing need `dart:io`.
- Smart card or secure element access. The E-SDC device owns that.

### 1.2 Terms

One name is used for each thing in this document and in the code.

| Term | Meaning |
|---|---|
| SDC | Sales data controller. It signs invoices. |
| V-SDC | Remote SDC reached over HTTPS with a client certificate and a PAC header. |
| E-SDC | SDC device on the local network reached over HTTP and unlocked with a PIN. |
| PAC | 6 character code that authorises V-SDC calls. |
| PIN | 4 digit code that unlocks the E-SDC secure element. |
| Tax label | One letter code such as `A` that an item carries. A label maps to a rate in the current tax rates. |
| Tax rates | The rate table that the SDC returns from `status`. |
| Draft | The invoice being edited. It is not stored. |
| Invoice | A signed invoice stored locally. The Android app calls it a journal. |
| Receipt | The text and QR code that the SDC returns for an invoice. |
| Catalog item | A sellable item with a name, price and tax labels. |
| Request id | 32 character id sent in the `RequestId` header. The SDC uses it to return an already signed invoice. |

## 2. Current app summary

- About 14,400 lines of Kotlin and Java, 10 activities, 14 fragments, 50 layouts.
- Stack: Dagger 2, Retrofit and OkHttp, Gson, Realm, EncryptedSharedPreferences, EventBus, iText 5, ZXing, Firebase Crashlytics.
- Realm file `taxcore3.realm`, schema version 4, six models: `Cashier`, `Cert`, `Item`, `Taxes`, `TaxesSettings`, `Journal`.
- Four languages: `en`, `fr`, `sr`, `bs`. 428 string keys.
- Tests cover four pure classes: `TaxExcludedCalculator`, `ErrorResponse`, `SdcErrorHelper`, `SignJournalData`.

### 2.1 Problems the rewrite removes

| Problem | Where it is today |
|---|---|
| Request building, hashing, signing, recovery, validation and persistence live in one 1,733 line fragment | `ui/invoice/InvoiceFragment.kt` |
| The certificate, PAC and configuration flow exists twice and the copies differ | `DashboardActivity.kt`, `SDCServerFragment.kt` |
| Global mutable singletons hold the draft, the filters and the session | `InvoiceManager`, `CatalogManager`, `JournalManager`, `AppSession` |
| Request fields are read from view tags and button texts | `InvoiceFragment.buildInvoiceRequest` |
| Two preference stores and two sources for "configured" | `PrefService`, default `SharedPreferences`, `AppSession` |
| Database rows have no keys or relations. Invoice items are a JSON string. One column named `id` holds the receipt text | `data/realm/Journal.kt` |
| Money is `Double`. Rounding uses `BigDecimal(double)` | `DoubleExtension.kt` |
| TLS trusts every server certificate and every host name | `MyTrustManager.kt`, `TrustAuthority.kt` |
| File, unzip and database work runs on the main thread | `DownloadService.kt`, Realm config |

## 3. Scope

### 3.1 Features in scope

All features of Android 4.0.0.

- Startup checks and tax rate refresh.
- Dashboard with configuration state and four entry tiles.
- SDC configuration for V-SDC and E-SDC, protocol version v3 or v4, certificate download.
- Draft editing, signing, request id recovery, receipt preview.
- Invoice copy and refund from a stored invoice.
- Receipt print, PDF share and PDF save.
- Catalog list, search, filter, add, edit, delete, favourite, import, export.
- Invoice list, sort, filter, import, export, export and clear.
- Cashiers, tax rates view, language, about.
- Import of invoice and catalog files exported by the Android app.

### 3.2 Added for desktop

- Responsive layouts for wide windows, section 9.5.
- Keyboard navigation, shortcuts and USB barcode scanners, section 10.3.
- Native file dialogs and the system print dialog.
- Installers for Windows, macOS and Linux.

## 4. Architecture

### 4.1 Layers

Four layers. A layer imports only from the layers below it.

| Layer | Holds | May import | Must not import |
|---|---|---|---|
| Presentation | Screens, widgets, controllers, routing | Application, Domain | Drift, Dio, platform plugins |
| Application | Use cases that coordinate more than one repository, for example signing | Domain, repository classes | Flutter widgets |
| Domain | Entities, value types, rules, calculators, validators. Pure Dart | Dart SDK, `decimal` | Flutter, Drift, Dio, JSON annotations |
| Data | Repositories, Drift tables and DAOs, SDC API clients, DTOs, secure storage, file codecs, platform adapters | Domain | Presentation |

Rules that keep the layers honest.

- A widget never calls a DAO or an API client. It reads a controller or a provider.
- A controller holds screen state and calls use cases or repositories. It contains no protocol or SQL knowledge.
- DTOs and Drift row classes stay in the data layer. Repositories return domain entities.
- Domain code takes no `BuildContext` and returns no localised strings. It returns typed failures, and the presentation layer maps a failure to a message.
- An abstract class exists only where two implementations exist at runtime. That applies to the platform adapters in section 10. Repositories are concrete classes, and tests override their providers.
- An `import_lint` or `custom_lint` rule set fails CI when a layer rule is broken.

### 4.2 Project structure

Feature first. Code shared by two or more features lives in `core`.

```
lib/
  main.dart
  app/
    app.dart                  MaterialApp.router, theme, locale
    router.dart               go_router configuration
    bootstrap.dart            startup sequence, error reporting
  core/
    design_system/
      tokens/                 colours, spacing, radii, typography, sizes
      theme/                  ThemeData, theme extensions
      atoms/
      molecules/
      organisms/
      layout/                 breakpoints, page scaffolds
    domain/                   Money, Quantity, TaxLabel, AppFailure
    database/                 Drift database, tables, migrations
    sdc/                      SDC client, DTOs, TLS, error parsing
    security/                 secure storage, certificate parsing
    platform/                 printing, scanning, file dialogs, share
    l10n/                     ARB files
  features/
    startup/
    dashboard/
    configuration/            V-SDC, E-SDC, certificates, protocol version
    invoicing/                draft, signing, receipt
    invoices/                 stored invoice list, filter, import, export
    catalog/
    cashiers/
    taxes/
    settings/                 hub, language, about
```

Each feature has up to four folders: `presentation`, `application`, `domain`, `data`. A simple feature such as `taxes` omits the folders it does not need.

### 4.3 State management and dependency injection

Riverpod 3 with code generation is the single mechanism for both.

- `@riverpod` providers expose repositories, use cases and platform adapters.
- A `Notifier` or `AsyncNotifier` per screen section that mutates data.
- Drift `watch` queries are exposed as stream providers, so lists update without manual refresh. This replaces EventBus and `onResume` reloads.
- Session secrets live in a `SessionCredentials` notifier in memory. It replaces `AppSession`.
- No global mutable objects. The draft lives in `DraftController`, scoped to the invoicing route.

### 4.4 Navigation

`go_router` with typed routes. Section 8.1 lists the routes. A route result returns the new catalog item id to the draft screen. This replaces `startActivityForResult`.

### 4.5 Error handling

- One sealed type `AppFailure` in `core/domain` with these cases: `NetworkUnreachable`, `Timeout`, `TlsFailure`, `CredentialRejected`, `SdcStatusError(code)`, `SdcValidationError(fields)`, `HttpError(status)`, `InvalidResponse`, `StorageFailure`, `FileFormatFailure(kind)`, `CertificateFailure(kind)`.
- Repositories and use cases return `Result<T, AppFailure>` and do not throw for expected failures.
- One function in the presentation layer maps `AppFailure` to a localised message. It replaces `SdcErrorHelper.configErrorMessage`, `showSdcErrorResponse` and the dead `String.showErrorMessage`.
- Unexpected exceptions go to the error reporter with a stack trace. No empty catch blocks.
- Error reports never contain PAC, PIN, passwords, receipt text, TIN or buyer data. A report carries the failure kind, the HTTP status and the numeric SDC codes, as `InvoiceFragment.recordNonFatal` does today.

### 4.6 Packages

| Purpose | Package |
|---|---|
| State and injection | `flutter_riverpod`, `riverpod_annotation`, `riverpod_generator` |
| Routing | `go_router` |
| Database | `drift`, `drift_flutter`, `sqlite3_flutter_libs` |
| HTTP | `dio` with `IOHttpClientAdapter` |
| DTO and entity code generation | `json_serializable`, `freezed` |
| Decimal arithmetic | `decimal` |
| Secure storage | `flutter_secure_storage` |
| Localisation | `flutter_localizations`, `intl` |
| PDF and printing | `pdf`, `printing` |
| Camera barcode scanning on mobile | `mobile_scanner` |
| File dialogs | `file_selector` |
| Share sheet on mobile | `share_plus` |
| Zip extraction | `archive` |
| Ids | `uuid` |
| App version | `package_info_plus` |
| Network state | `connectivity_plus` |
| Error reporting | `sentry_flutter` |
| Tests | `flutter_test`, `mocktail`, `drift_dev` schema tests |

One package per task. Adding a second HTTP client, a second state library or a second storage mechanism needs a recorded reason.

## 5. Domain model

### 5.1 Value types

| Type | Representation | Rule |
|---|---|---|
| `Money` | Integer minor units, 2 decimals | All arithmetic on integers. Created from user text or `Decimal`. |
| `Quantity` | Integer thousandths, 3 decimals | Minimum 0.001. |
| `TaxLabel` | Non-empty string | Compared case sensitively. |
| `TaxCategoryType` | Enum `onNet` 0, `onTotal` 1, `amountPerQuantity` 2 | Unknown values map to `unknown` and block v4 signing. |
| `RequestId` | 32 hex characters | UUID v4 without dashes. |
| `ReferenceNumber` | String matching `^[0-9a-zA-Z]{8}-[0-9a-zA-Z]{8}-[0-9]+$` | |

A line total is `round_half_up(unit_price × quantity, 2)`, computed with `Decimal`. The invoice total is the sum of the line totals. The payment amount equals the invoice total. This fixes the Android mismatch between the unrounded payment amount and the rounded item totals.

### 5.2 Enums and wire values

| Enum | Wire values |
|---|---|
| `InvoiceType` | `Normal`, `Proforma`, `Copy`, `Training`, `Advance` |
| `TransactionType` | `Sale`, `Refund` |
| `PaymentType` | `Other`, `Cash`, `Card`, `Check`, `WireTransfer`, `Voucher`, `MobileMoney` |
| `InvoiceCategory` (v4) | `B2C`, `B2B`, `B2G`, `G2C`, `G2B`, `G2G` |
| `DocumentFunction` (v4) | `DebitNote`, `CreditNote`, `CancellationInvoice`, `ReplacementInvoice` |
| `ProtocolVersion` | `v3`, `v4` |
| `SdcMode` | `vsdc`, `esdc` |

Defaults: `Normal`, `Sale`, `Cash`, `B2C`, `v3`, `vsdc`.

The wire values are the names in the protocol documentation. The Android app sends them in lower case. Readers of stored and imported data match the values without case.

`Advance` is in the protocol and not in the Android app. The enum has the value so that imported and looked up invoices parse. The type picker does not offer it in the first release, decision D10.

Every invoice type combines with both transaction types. The SDC returns the pair as two letters in `invoiceCounterExtension`, for example `NS` for Normal Sale and `CR` for Copy Refund. A Copy gets a new SDC invoice number. Training, Copy and Proforma do not change tax liability.

### 5.3 Entities

- `CatalogItem`: id, name, barcode, unit price, unit, item code, favourite flag, tax labels.
- `TaxRate`: label, category name, category type, rate, display unit.
- `Cashier`: id, code, name, active flag.
- `Certificate`: id, file name, display name, subject fields, V-SDC URL, country, environment.
- `SdcConfiguration`: mode, protocol version, active certificate, E-SDC URL, UID, environment, API URL, country, logo URL, location name.
- `Draft`: lines, invoice type, transaction type, payment type, buyer TIN, buyer cost center, reference number, reference time, and the v4 fields.
- `DraftLine`: catalog item snapshot and quantity.
- `Invoice`: the stored signed invoice with its lines, tax items and receipt.
- `ReceiptDocument`: parsed receipt text, section 8.7.

### 5.4 Rules

Each rule is a pure function or class with unit tests.

**Draft validation.** `DraftValidator.validate(draft, protocolVersion, taxRates)` returns a list of field errors. The sign button is enabled when the list is empty and no sign is running.

| Rule | Applies to |
|---|---|
| At least one line | v3, v4 |
| Every line has at least one tax label and no label twice | v3, v4 |
| Buyer cost center is sent only when buyer TIN is set | v3, v4 |
| Reference time is sent only when a reference number is set | v3, v4 |
| Tax excluded unit price and taxable amount are not negative | v4 |
| Reference number is required when invoice type is `copy`, or transaction type is `refund`, or a document function is set | v3, v4 |
| Reference number, when present, matches the reference pattern | v3, v4 |
| Buyer TIN is required when the invoice category is B2B, B2G, G2B or G2G | v4 |
| Buyer TIN is required when date of supply is set | v4 |
| Every tax label on the draft exists in the current tax rates | v4 |
| Every tax label on the draft has a known category type | v4 |
| Credit note explanation is sent only for `CreditNote`. Debit note explanation is sent only for `DebitNote` | v4 |

The required rule reads the draft fields. It does not depend on which control the user touched, which removes the Android flags `isNewInvoiceTypeCopy` and `isNewTransactionTypeRefund`.

**Tax excluded amounts, v4.** Port `TaxExcludedCalculator` and its tests unchanged.

1. `a = total − Σ rate(amountPerQuantity) × quantity`
2. `b = a × 100 / (100 + Σ rate(onTotal))`
3. `net = b × 100 / (100 + Σ rate(onNet))`
4. `taxableAmount = round_half_up(net, 4)`
5. `unitPriceTaxExcluded = round_half_up(net / quantity, 4)`

Use `Decimal` with at least 34 significant digits for the divisions, to match `MathContext.DECIMAL128`.

**Same sale check.** Port `SignJournalData.isSameSale`. It compares buyer TIN, cost center, the three type values, and each line by name, barcode, quantity, price and tax labels in order.

**PAC.** The PAC is reused for 15 minutes after the last successful use. It is cleared when the V-SDC rejects it: HTTP 401 or 403, or a body that contains `PAC`.

**PIN.** The E-SDC keeps a verified PIN in its memory until the card is removed or the device restarts. The POS does not keep the PIN after `POST pin` returns `0100`. The POS asks for the PIN when `status.isPinRequired` is true, or when a call returns code `1500`, `2100` or `2110`.

**Catalog item validation.**

| Field | Rule |
|---|---|
| Name | 1 to 1000 characters. The protocol limit is 2048 |
| Unit price | Greater than 0, at most 12 integer digits and 2 decimals |
| Barcode | Empty, or 8 to 14 digits. The protocol limit for `gtin` |
| Unit | v4 only, at most 5 characters |
| Item code | v4 only, at most 20 characters |
| Tax labels | At least one |
| Name uniqueness | Case insensitive, checked on create and on edit |

## 6. Database

SQLite through Drift. One database file `taxcore_pos.sqlite` in the application support directory. Foreign keys are enabled with `PRAGMA foreign_keys = ON`. Writes that touch more than one table run in a transaction. All database work runs on Drift's background isolate.

### 6.1 Design changes from Realm

| Realm today | New schema |
|---|---|
| `Journal` has no key. `id` holds the receipt text. `ID` holds the encrypted data | `invoices` has an integer key, a unique `invoice_number`, and columns named for their content |
| Invoice items are a JSON string of catalog rows | `invoice_items` and `invoice_item_tax_labels` tables |
| v4 fields are not stored | Columns on `invoices` and `invoice_items` |
| Each catalog item embeds copies of tax name, rate and value | `catalog_item_tax_labels` stores the label only. Name and rate come from a join with `tax_rates` |
| `TaxesSettings` has no key | `tax_rates.label` is the primary key |
| Active cashier is a flag with no constraint | Partial unique index allows one active cashier |
| Certificate data is a Base64 string, matched by substring of the name | `certificates.pfx` is a blob. `file_name` is unique |
| Configuration is spread over about 20 preference keys | One typed row in `sdc_configuration` |
| Pending sign request is two preference keys | One row in `pending_sign_requests`, written in a transaction |
| Money and quantity are `Double` | Integer minor units and integer thousandths |
| Dates are strings parsed in memory for filtering | ISO 8601 text in one format, indexed, filtered in SQL |
| No indexes | Indexes on every search and sort column |

### 6.2 Tables

Types are SQLite types. `ts` means an ISO 8601 UTC text timestamp written by Drift.

**`catalog_items`**

| Column | Type | Constraints |
|---|---|---|
| `id` | TEXT | Primary key, UUID |
| `name` | TEXT | Not null, `COLLATE NOCASE`, unique |
| `barcode` | TEXT | Nullable |
| `unit_price_minor` | INTEGER | Not null, check `> 0` |
| `unit` | TEXT | Nullable |
| `item_code` | TEXT | Nullable |
| `is_favorite` | INTEGER | Not null, default 0 |
| `created_at`, `updated_at` | ts | Not null |

Indexes: `barcode`, `is_favorite`.

**`catalog_item_tax_labels`**

| Column | Type | Constraints |
|---|---|---|
| `item_id` | TEXT | References `catalog_items(id)` on delete cascade |
| `label` | TEXT | Not null |

Primary key `(item_id, label)`. Index on `label`. A label with no row in `tax_rates` is an invalid label. No foreign key to `tax_rates`, because a tax rate sync must not delete item labels.

**`tax_rates`**

| Column | Type | Constraints |
|---|---|---|
| `label` | TEXT | Primary key |
| `category_name` | TEXT | Not null |
| `category_type` | INTEGER | Nullable. Null means unknown |
| `rate` | TEXT | Not null, decimal string |
| `category_order` | INTEGER | Nullable |
| `group_id` | INTEGER | Nullable |
| `valid_from` | TEXT | Nullable |
| `synced_at` | ts | Not null |

A sync replaces all rows in one transaction.

**`cashiers`**

| Column | Type | Constraints |
|---|---|---|
| `id` | TEXT | Primary key, UUID |
| `code` | TEXT | Not null, unique |
| `name` | TEXT | Not null |
| `is_active` | INTEGER | Not null, default 0 |
| `created_at` | ts | Not null |

Unique index on `is_active` where `is_active = 1`.

**`certificates`**

| Column | Type | Constraints |
|---|---|---|
| `id` | TEXT | Primary key, UUID |
| `file_name` | TEXT | Not null, unique |
| `display_name` | TEXT | Not null |
| `pfx` | BLOB | Not null |
| `subject` | TEXT | Not null |
| `serial_number` | TEXT | Nullable. Shown as UID |
| `organisation_unit` | TEXT | Nullable. Shown as location |
| `vsdc_url` | TEXT | Not null |
| `tin_oid` | TEXT | Nullable |
| `country` | TEXT | Nullable. Enum name |
| `environment` | TEXT | Nullable. Enum name |
| `not_after` | ts | Nullable |
| `imported_at` | ts | Not null |

The certificate password is in secure storage under the key `cert_password.<id>`. The blob is password protected PKCS12.

**`sdc_configuration`**

One row. `id` is fixed at 1 by a check constraint.

| Column | Type | Constraints |
|---|---|---|
| `id` | INTEGER | Primary key, check `= 1` |
| `mode` | TEXT | Not null, `vsdc` or `esdc` |
| `protocol_version` | TEXT | Not null, `v3` or `v4` |
| `is_configured` | INTEGER | Not null, default 0 |
| `active_certificate_id` | TEXT | Nullable, references `certificates(id)` on delete set null |
| `esdc_url` | TEXT | Nullable |
| `uid` | TEXT | Nullable |
| `environment_name` | TEXT | Nullable |
| `taxcore_api_url` | TEXT | Nullable |
| `country_code` | TEXT | Nullable |
| `logo_url` | TEXT | Nullable |
| `location_name` | TEXT | Nullable |
| `supported_languages` | TEXT | Nullable. JSON array from `status`, used for `Accept-Language` |
| `configured_at` | ts | Nullable |

`is_configured` is the single source for the configured state.

**`app_settings`**

One row. Columns: `id` fixed at 1, `locale` TEXT default `en`.

**`invoices`**

| Column | Type | Constraints |
|---|---|---|
| `id` | INTEGER | Primary key, autoincrement |
| `invoice_number` | TEXT | Not null, unique |
| `request_id` | TEXT | Nullable, unique |
| `sdc_time` | TEXT | Not null. ISO 8601 local time with offset, exactly as the SDC returned it |
| `sdc_time_utc` | ts | Not null. The same instant in UTC, for sorting and filtering |
| `pos_time` | TEXT | Nullable. The `dateAndTimeOfIssue` that was sent |
| `pos_number` | TEXT | Nullable. The `invoiceNumber` that was sent |
| `invoice_type` | TEXT | Not null |
| `transaction_type` | TEXT | Not null |
| `payment_type` | TEXT | Not null |
| `invoice_category` | TEXT | Nullable, v4 |
| `document_function` | TEXT | Nullable, v4 |
| `date_of_supply` | TEXT | Nullable, v4 |
| `buyer_tin` | TEXT | Nullable |
| `buyer_cost_center` | TEXT | Nullable |
| `cashier_code` | TEXT | Nullable |
| `reference_number` | TEXT | Nullable |
| `reference_time` | TEXT | Nullable |
| `additional_fields` | TEXT | Nullable. JSON object of the v4 additional fields |
| `total_minor` | INTEGER | Not null |
| `receipt_text` | TEXT | Not null |
| `qr_code` | BLOB | Nullable. Decoded image bytes |
| `verification_url` | TEXT | Nullable |
| `messages` | TEXT | Nullable |
| `requested_by`, `signed_by` | TEXT | Nullable |
| `invoice_counter`, `invoice_counter_extension` | TEXT | Nullable |
| `encrypted_internal_data`, `signature` | TEXT | Nullable |
| `total_counter` | INTEGER | Nullable |
| `transaction_type_counter` | INTEGER | Nullable |
| `tax_group_revision` | INTEGER | Nullable |
| `business_name`, `tin`, `location_name`, `address`, `district`, `mrc` | TEXT | Nullable |
| `protocol_version` | TEXT | Nullable |
| `sdc_mode` | TEXT | Nullable |
| `origin` | TEXT | Not null. `signed`, `recovered` or `imported` |
| `created_at` | ts | Not null |

Indexes: `sdc_time_utc`, `buyer_tin`, `(invoice_type, transaction_type)`.

**`invoice_items`**

| Column | Type | Constraints |
|---|---|---|
| `id` | INTEGER | Primary key, autoincrement |
| `invoice_id` | INTEGER | References `invoices(id)` on delete cascade |
| `position` | INTEGER | Not null |
| `name` | TEXT | Not null |
| `barcode` | TEXT | Nullable |
| `quantity_milli` | INTEGER | Not null |
| `unit_price_minor` | INTEGER | Not null |
| `total_minor` | INTEGER | Not null |
| `unit`, `item_code` | TEXT | Nullable |
| `catalog_item_id` | TEXT | Nullable, references `catalog_items(id)` on delete set null |

Unique `(invoice_id, position)`.

**`invoice_item_tax_labels`**: `invoice_item_id` references `invoice_items(id)` on delete cascade, `label` TEXT. Primary key on both.

**`invoice_tax_items`**: the `taxItems` array of the sign response. Columns `invoice_id`, `position`, `label`, `category_name`, `category_type` INTEGER, `rate` TEXT, `amount` TEXT, `taxable_amount_per_label` TEXT nullable for v4. Amounts are decimal strings, because the SDC returns up to 4 decimals.

**`pending_sign_requests`**

| Column | Type | Constraints |
|---|---|---|
| `request_id` | TEXT | Primary key |
| `sale_snapshot` | TEXT | Not null. JSON of the draft fields that `isSameSale` compares and that an invoice row needs |
| `sdc_mode`, `protocol_version` | TEXT | Not null |
| `created_at` | ts | Not null |

The table holds at most one row.

### 6.3 Queries the schema must serve

| Query | Served by |
|---|---|
| Catalog quick search by name or barcode | `LIKE` on `name` with NOCASE, or `barcode LIKE` when the query is all digits |
| Catalog filter by name, price, barcode, labels | Indexed columns. Label filter uses `EXISTS` per selected label with equality |
| Barcode scan lookup | `barcode = ?` |
| Invoice list sorted by SDC time | Index on `sdc_time_utc` |
| Invoice filter by number, buyer TIN, types, time range | Indexed columns. Time bounds are inclusive |
| Copy or refund from an invoice | `invoices` joined with `invoice_items` and labels |
| Invalid label display | Left join `catalog_item_tax_labels` to `tax_rates` |

### 6.4 Schema migrations

- `schemaVersion` starts at 1.
- Each schema change adds a step in `MigrationStrategy.onUpgrade` and a generated schema snapshot through `drift_dev schema dump`.
- A migration test per version uses `drift_dev` schema verification.
- No destructive fallback. A failed migration stops startup with an error screen and leaves the file untouched.

### 6.5 Secrets

| Secret | Store | Key |
|---|---|---|
| Certificate password | `flutter_secure_storage` | `cert_password.<certificate id>` |
| PAC for the startup tax refresh | `flutter_secure_storage` | `vsdc_pac` |
| PIN | Memory only | |
| PAC in a session | Memory, 15 minute reuse | |

Values are stored as given. The Android Base64 layer and the unused second PAC key are not carried over. Backup stays disabled for the database and the secure store on Android and iOS, as it is today.

## 7. SDC integration

### 7.1 Client structure

- `SdcApi` is one class with the endpoint methods. V-SDC and E-SDC share the paths and bodies.
- `SdcTransport` builds the Dio instance for a mode. The V-SDC transport adds the client certificate and the `PAC` header. The E-SDC transport adds neither.
- `SdcRepository` returns domain results and maps errors to `AppFailure`.
- DTOs use `json_serializable` with `includeIfNull: true`. Response DTOs ignore unknown keys.

### 7.2 Endpoints

`{v}` is `v3` or `v4` from `sdc_configuration.protocol_version`. The v4 paths differ from v3 only in the version segment, except for Create Invoice, which adds fields. The V-SDC base URL comes from the certificate. The E-SDC base URL is `http://<ip>:<port>`. No URL is hard coded.

All calls send `Accept: application/json`. Calls with a body send `Content-Type: application/json`. Timeouts are 40 seconds for connect, send and receive.

| Call | Method and path | V-SDC | E-SDC |
|---|---|---|---|
| Create Invoice | `POST api/{v}/invoices` | Client certificate, `PAC`, `RequestId`, `Accept-Language` | `RequestId`, `Accept-Language` |
| Get Last Signed Invoice | `GET api/{v}/invoices/{requestId}` | Client certificate, `PAC` | No authentication |
| Get Status | `GET api/{v}/status` | Client certificate, `PAC` | No authentication |
| Get Environment Parameters | `GET api/{v}/environment-parameters` | Client certificate, `PAC` | No authentication |
| Verify PIN | `POST api/{v}/pin` | Not available | Body is the 4 digit PIN |
| Attention | `GET api/{v}/attention` | No authentication | HTTP 200 means available |
| Certificate download | `GET <full URL>` | Not an SDC call | Response content type must contain `application/zip` |

Header rules.

- `RequestId` is at most 32 characters. The SDC returns it in the response header.
- `Accept-Language` lists language tags from `status.supportedLanguages`, in the order the POS prefers, separated by semicolons. It sets the language and the date and number formats of the receipt text. The app puts the tag that matches the app locale first, then the rest. The header is omitted when no supported languages are stored. The SDC answers HTTP 406 when none of the listed languages is supported, and the app retries once without the header.
- `PAC` is sent only to the V-SDC.

### 7.3 Create Invoice request

Null fields are sent as JSON `null`. An empty string is never sent, because the SDC rejects it with code 2802 or 2803. Amounts and quantities are JSON numbers, never strings.

**Invoice fields, v3 and v4**

| Field | Required | Type and limit | Value in this app |
|---|---|---|---|
| `dateAndTimeOfIssue` | No | ISO 8601 local date and time, for example `2026-04-07T16:30:55.303` | Device time when the request is built. The receipt prints it as POS Time |
| `cashier` | No. Mandatory in Fiji, Samoa and Vanuatu | String, 50 | Code of the active cashier, or null |
| `buyerId` | No | String, 20 | Buyer TIN, or null |
| `buyerCostCenterId` | No. Needs `buyerId` | String, 50 | Buyer cost center, or null |
| `invoiceType` | Yes | `Normal`, `Proforma`, `Copy`, `Training`, `Advance` | Draft value |
| `transactionType` | Yes | `Sale`, `Refund` | Draft value |
| `payment` | Yes, at least one | Array | One entry with the invoice total |
| `invoiceNumber` | No | String, 60 | POS number, see below |
| `referentDocumentNumber` | For every Copy and Refund | String, 50, format `requestedBy-signedBy-ordinal` | SDC invoice number of the referenced invoice, or null |
| `referentDocumentDT` | No. Needs `referentDocumentNumber` | ISO 8601 local date and time. Must be earlier than the new SDC time | SDC time of the referenced invoice, or null |
| `options` | No | `omitQRCodeGen`, `omitTextualRepresentation`, each `"0"` or `"1"` | Not sent. The app needs the QR code and the receipt text |
| `items` | Yes, at least one | Array | Draft lines |

**Invoice fields, v4 only**

| Field | Required | Type and limit | Value in this app |
|---|---|---|---|
| `invoiceCategory` | Yes | `B2C`, `B2B`, `B2G`, `G2C`, `G2B`, `G2G`. All but `B2C` and `G2C` need `buyerId` | Draft value |
| `dateOfSupply` | No. Needs `buyerId` | ISO 8601 local date, for example `2026-04-06` | Draft value, or null |
| `documentFunction` | No. Needs `referentDocumentNumber` | `DebitNote`, `CreditNote`, `CancellationInvoice`, `ReplacementInvoice` | Draft value, or null |
| `invoiceAdditionalFields` | No | Dictionary. Key 64, value 256. Keys match without case | See below |

Well known keys of `invoiceAdditionalFields`: `buyerName`, `buyerAddress`, `sellerBankAccount`, `invoiceNote`, `paymentDueDate`, `projectName`, `creditNoteExplanation`, `debitNoteExplanation`. `paymentDueDate` is a local date such as `2026-05-07`. The SDC does not validate it as a date. Blank values are dropped. The field is null when no key is left. The credit and debit explanations are sent only with the matching document function.

**Item fields**

| Field | Required | Type and limit | Value in this app |
|---|---|---|---|
| `gtin` | No. Mandatory in Republic of Srpska | String, 8 to 14 | Barcode, or null |
| `name` | Yes | String, 2048 | Item name |
| `quantity` | Yes | Decimal(14,3), minimum 0.001 | 3 decimals |
| `labels` | Yes, at least one, no duplicates | Array of strings | Tax labels |
| `unitPrice` | Yes | Decimal(28,4) | 2 decimals |
| `totalAmount` | Yes | Decimal(28,4) | Unit price times quantity, 2 decimals, half up |
| `unitPriceTaxExcluded` | v4, yes | Decimal(28,4), not negative | Section 5.4, 4 decimals |
| `taxableAmount` | v4, yes | Decimal(28,4), not negative | Section 5.4, 4 decimals |
| `itemAdditionalFields` | v4, no | Dictionary. Well known keys `unit` (5) and `itemCode` (20). Both print on the receipt | From the catalog item. Null when both are blank |

**Payment fields**

| Field | Required | Type and limit | Value in this app |
|---|---|---|---|
| `amount` | Yes | Decimal(28,4) | Invoice total. The protocol asks for the amount that stays in the register, not the amount tendered |
| `paymentType` | Yes | `Other`, `Cash`, `Card`, `Check`, `WireTransfer`, `Voucher`, `MobileMoney` | Draft value |
| `paymentAdditionalFields` | v4, no | Dictionary | Null |

**POS number.** The documentation defines the POS number as the accreditation id of the POS and its software version, joined by a slash, for example `80/2.0.0`. It must be on every invoice. The app sends `<accreditation id>/<app version>` in `invoiceNumber`. The accreditation id is a build setting per flavour. When it is not set, the app sends the app version alone, as the Android app does. Decision D5.

**Fields the Android app sends that the protocol does not define.** A top level `paymentType` and a `hash` with an MD5 of the body. The rewrite sends neither. Phase 0 confirms on the sandbox and on an E-SDC device that requests without them are accepted.

### 7.4 Responses

**Create Invoice and Get Last Signed Invoice**

| Field | Type | Meaning |
|---|---|---|
| `requestedBy` | String | UID of the taxpayer secure element |
| `signedBy` | String | UID of the SDC secure element |
| `sdcDateTime` | String | ISO 8601 local time with offset, for example `2026-07-17T09:08:55+02:00` |
| `invoiceCounter` | String | `transactionTypeCounter/totalCounter` and the extension, for example `14/17NS` |
| `invoiceCounterExtension` | String | First letters of invoice type and transaction type |
| `invoiceNumber` | String | SDC invoice number, `requestedBy-signedBy-totalCounter` |
| `taxItems` | Array | See below |
| `verificationUrl` | String | |
| `verificationQRCode` | String, optional | Base64 of a GIF image |
| `journal` | String, optional | Receipt text |
| `messages` | String, optional | Text the POS must print or show |
| `encryptedInternalData`, `signature` | String | Base64 |
| `totalCounter`, `transactionTypeCounter`, `taxGroupRevision` | Integer | |
| `totalAmount` | Decimal(14,2) | |
| `businessName`, `tin`, `locationName`, `address`, `district` | String | From the certificate subject |
| `mrc` | String | `ProductCode-ProductVersionCode-DeviceSerialNumber` |

`taxItems` entries: `categoryType` (integer 0, 1 or 2), `label`, `amount`, `rate`, `categoryName`, and for v4 `taxableAmountPerLabel`. The documentation says amounts come with 2 decimals, and its example shows 4. The parser accepts both.

- Get Last Signed Invoice returns `null` when the request id is unknown. An E-SDC is only required to keep the last response until the next request. The lookup therefore runs before any other sign, which the sequence in section 7.8 guarantees.
- An empty 2xx body is a null response, not a parse error.
- `messages` is shown on the receipt screen when it is not empty and not `Success`.
- The response parser ignores unknown fields. The documentation says the field lists can grow.

**Get Status**

| Field | From | Use |
|---|---|---|
| `sdcDateTime` | Both | Not stored |
| `supportedLanguages` | Both | Stored for `Accept-Language` |
| `uid` | Both | Stored, shown on the dashboard for E-SDC |
| `taxCoreApi` | Both | Stored |
| `currentTaxRates{validFrom, groupId, taxCategories[{name, categoryType, orderId, taxRates[{rate, label}]}]}` | Both | Replaces `tax_rates` |
| `allTaxRates` | Both | Not stored |
| `isPinRequired` | E-SDC | True means the app asks for the PIN before the next sign |
| `auditRequired` | E-SDC | True shows the audit warning |
| `gsc` | E-SDC | General status codes |
| `mssc` | E-SDC | Manufacturer codes, shown as they are |
| `lastInvoiceNumber`, `protocolVersion`, `secureElementVersion`, `hardwareVersion`, `softwareVersion`, `deviceSerialNumber`, `make`, `model` | E-SDC | Make, model, software version and serial number are shown on the E-SDC settings screen. Not stored |

The V-SDC status has no `gsc`. A missing `gsc` means no errors.

**Get Environment Parameters**: `organizationName`, `serverTimeZone`, `street`, `city`, `country`, `endpoints{taxpayerAdminPortal, taxCoreApi, vsdc, root}`, `environmentName`, `logo`, `ntpServer`, `supportedLanguages`.

**Verify PIN.** The request body is the PIN, 4 ASCII digits. The response is one status code as a string.

| Code | Meaning | App action |
|---|---|---|
| `0100` | PIN correct | Continue |
| `2100` | PIN wrong | Ask again |
| `2110` | Card locked. Permanent | Stop. Message says the card must be returned to the tax authority |
| `1300` | No smart card | Stop with the message |
| `2210`, `2220`, `2230`, `2400` | Secure element locked, not reachable, protocol mismatch, SDC not configured | Stop with the message |
| `2806` | PIN format invalid | Ask again |
| `1999` | Undefined warning | Stop with the message |

The documentation shows the request body as plain digits, `1234`. The Android app sends a JSON string, `"1234"`, and that form works with deployed devices. The app sends the JSON string. The response parser accepts the code with or without quotes. Phase 0 tests both request forms on an E-SDC device.

**Errors.** `{message, modelState[{property, errors[code]}]}`. `property` is a path such as `items[0].labels[0]`, or an empty string. Keys are matched without case. Port the Android parser and its tests. The format is the same in v3 and v4.

**Status and error codes**

| Code | Kind | Meaning | Applies to |
|---|---|---|---|
| 0000 | Info | All OK | Both |
| 0100 | Info | PIN OK | E-SDC |
| 0210, 0220 | Info | Internet available, unavailable | E-SDC |
| 1100 | Warning | Storage 90% full | E-SDC |
| 1300 | Warning | Smart card is not present | E-SDC |
| 1400 | Warning | Audit required | E-SDC |
| 1500 | Warning | PIN code required | E-SDC |
| 1999 | Warning | Undefined warning | E-SDC |
| 2100 | Error | PIN not OK | E-SDC |
| 2110 | Error, permanent | Card locked | E-SDC |
| 2210 | Error | Secure element locked until audit | E-SDC |
| 2220 | Error | Secure element communication failed | E-SDC |
| 2230 | Error | Secure element protocol mismatch | E-SDC |
| 2310 | Error | Invalid tax labels | Both |
| 2400 | Error | SDC not configured | E-SDC |
| 2800 to 2808 | Error | Field required, too long, too short, invalid length, out of range, invalid value, invalid format, list too short, list too long | Both |
| 2809 | Error, permanent | Secure element expired | E-SDC |
| 2811 to 2820 | Error, obsolete | Replaced by 2800, 2803 and 2805. Shown with the generic invalid field message | Both |

Each code maps to a localised string `esdc_status_XXXX`. An unknown code is shown as the number. In `status.gsc`, a code that starts with `2` blocks configuration, and a code that starts with `1` shows a warning and does not block. A 2310 on sign triggers a tax rate refresh.

### 7.5 TLS and certificates

**Certificate import.**

1. The user enters an `https://` URL.
2. The app downloads the zip on a background isolate and extracts it in memory.
3. It takes the first entry that ends with `.nochain.p12`.
4. The user enters the 8 character password. The app uppercases it, as Android does.
5. The app opens the PKCS12 to prove the password, parses the leaf certificate, and stores the row and the password.

**Certificate fields.** Custom extensions use the OID prefix `1.3.6.1.4.1.49952.X.Y.Z`.

| Part | Values |
|---|---|
| X, environment | 1 internal, 2 staging, 3 production, 4 pilot, 5 sandbox |
| Y, country | 2 Fiji, 5 WA US, 6 Samoa, 8 Serbia |
| Z, field | 5 backend API URL, 6 TIN, 7 V-SDC URL |

The documentation confirms field 5 as the TaxCore.API URL. The parser splits the OID into parts and matches Z by equality. Android matches by the last character of the OID string. The subject gives `SERIALNUMBER` as UID, `OU` as location, `CN` and `O`. Country gives the currency symbol and the fallback logo: `FJ$`, `WS$`, `US$`, `RSD`.

**Client authentication.** The V-SDC transport builds a `SecurityContext` with `useCertificateChainBytes` and `usePrivateKeyBytes` from the PKCS12 bytes and password. TLS 1.2 is the minimum.

**Server validation.** The V-SDC transport accepts every server certificate and host name, as the Android app does. This is decision D4. The acceptance is set in one place, `SdcTransport`, through `badCertificateCallback`, so a later change to validation touches one file. Section 11 states the consequence.

**E-SDC.** HTTP to an IPv4 address and port on the LAN, as today. Android needs `usesCleartextTraffic`. iOS and macOS need `NSAllowsLocalNetworking` and a local network usage description.

**Risk R1** in section 15 covers PKCS12 parsing in Dart.

### 7.6 Configuration flows

One use case, `ConfigureSdc`, serves the dashboard and the settings screen.

**V-SDC**

1. Pick a stored certificate or download one.
2. Ask for the certificate password when none is stored.
3. Ask for the PAC.
4. `GET environment-parameters`, then `GET status`.
5. In one database transaction: replace `tax_rates`, update `sdc_configuration` with the supported languages, set `is_configured`.
6. Store the password and the PAC in secure storage after step 5 succeeds. Android stores the password before the PAC is validated.

**E-SDC**

1. The user enters protocol, four IPv4 octets and a port from 1 to 65535.
2. Ping calls `GET attention` and reports the specific failure.
3. On save: `GET attention`, `GET status`, reject on an error code in `gsc`, show warnings, `GET environment-parameters`.
4. In one transaction: replace `tax_rates`, store the URL and environment, set `is_configured`.
5. The URL is stored only when step 3 succeeds. Android stores it before the check.

**Switching mode** clears the configuration, the tax rates and the session credentials after a confirmation dialog. The dialog shows for both directions when the app is configured.

**Changing protocol version** updates `sdc_configuration.protocol_version`. It then refreshes status when the app is configured, so the tax category types are known for v4.

### 7.7 Startup tax refresh

Runs when the app is configured, for the active mode.

- V-SDC with a stored PAC: `GET status`.
- E-SDC: `GET status`.
- Credential rejected: clear the configuration and show the rejected message.
- Any other failure: keep the stored tax rates and show the warning.
- The country code passed to the tax mapping comes from `sdc_configuration.country_code`. Android passes the TIN OID by mistake.

### 7.8 Signing

`SignInvoice` is one use case in `features/invoicing/application`. The controller observes its state and renders it.

**States**: `idle`, `needsCredential(kind)`, `verifyingPin`, `checkingPending`, `sending`, `lookingUp`, `signed(invoice)`, `recovered(invoice, sameSale)`, `outcomeUnknown`, `failed(failure)`.

**Sequence**

1. Validate the draft. Stop on errors.
2. V-SDC: use the session PAC when it is fresh, else go to `needsCredential`. E-SDC: a PIN is needed when the last status had `isPinRequired` true or the last call returned 1500.
3. E-SDC only: `GET attention`. A failure stops with a network error before anything is sent. Then, when a PIN is needed, ask for it and `POST pin`. Continue on `0100`. Any other code fails as the table in section 7.4 says. The app does not send the PIN before every sign, because the E-SDC remembers it.
4. Read `pending_sign_requests`.
   - A row exists: look up its request id.
     - Found: go to step 8 with the stored snapshot.
     - Not found: delete the row and continue.
     - Lookup failed: go to `outcomeUnknown`. The row stays.
5. Build the request body from the draft. Create a request id.
6. Insert the `pending_sign_requests` row and commit. Then send.
7. Classify the result.

   | Result | Action |
   |---|---|
   | 2xx with a body | Step 8 |
   | 2xx without a body, HTTP 502 or 504, timeout, or any error after the request left | Look up the request id. Found goes to step 8. Not found deletes the row and fails with "not signed". Lookup failure goes to `outcomeUnknown` |
   | DNS failure, connection refused, no route, TLS handshake failure | Delete the row. Fail with a network error. Keep the draft and credentials |
   | Any other non-2xx | Delete the row. Parse the error. Clear the PAC when the V-SDC rejected it. Mark the PIN as needed on 1500, 2100 or 2110. Fail |
   | HTTP 406 | Delete the row. Send once more without `Accept-Language`, with a new request id |

8. In one transaction: insert the invoice with its items, labels and tax items, update `sdc_configuration.location_name`, delete the pending row.
9. Compare the snapshot with the current draft.
   - Same sale: clear the draft and show the receipt.
   - Different sale: keep the draft, show the recovered invoice dialog, then the receipt.

`outcomeUnknown` shows a dialog with OK and a "discard check" action that deletes the pending row.

The use case runs outside the widget tree. A sign that completes after the screen closes still stores the invoice.

### 7.9 Differences from the Android app on the wire

The protocol documentation is the reference. Phase 0 checks each row on the sandbox V-SDC and on an E-SDC device before feature work depends on it.

| Item | Android 4.0.0 | Rewrite | Source |
|---|---|---|---|
| Enum values | Lower case, `normal`, `wiretransfer` | Documented names, `Normal`, `WireTransfer` | Request model |
| `hash` | MD5 of the body | Not sent | Not in the protocol |
| Top level `paymentType` | Sent | Not sent | Not in the protocol |
| `dateAndTimeOfIssue` | Not sent | Sent | Request model |
| `invoiceNumber` | App version | Accreditation id, slash, app version | POS number article |
| `referentDocumentDT` | `yyyy-MM-dd HH:mm:ss`, or `""` | ISO 8601, or null | Request model |
| `Accept` header | Not sent | Sent | All endpoints |
| `Accept-Language` header | Not sent | Sent on Create Invoice | Create Invoice |
| PIN call | Before every sign | Once, then on `isPinRequired` or 1500 | Verify PIN |
| Attention | Only from the Ping button | Before PIN and Create Invoice on E-SDC | Attention |
| E-SDC status fields | Only `gsc` read | `isPinRequired`, `auditRequired`, `mssc` and device fields read | Get Status |
| Warning codes in `gsc` | Ignored | Shown | Status and error codes |
| Empty strings | Possible for reference time | Never sent | JSON property types |
| Tax item fields | `label`, `rate`, `name`, `value` assumed | `categoryType`, `label`, `amount`, `rate`, `categoryName`, `taxableAmountPerLabel` | Response model |

### 7.10 Documented items this app does not cover

| Item | Documentation | This app |
|---|---|---|
| V-SDC client authentication with a smart card | The client authentication article asks a POS to support file certificates, smart cards and E-SDC | File certificates and E-SDC, as the Android app. Section 1.1 |
| `Advance` invoices | Invoice type 4, with reference number chains between advance and final invoices | Not offered in the first release, decision D10 |
| Additional fields specification | `GET <taxCoreApi>/api/v3/additional-fields` returns the fields a tax authority defines for an environment | Fixed well known keys, as the Android app. Decision D11 |
| Custom receipt layout | The Mapping article defines how request and response fields map to a custom receipt | Not used. The app prints the SDC receipt text |
| `options` | Lets the POS skip QR and receipt text | Not sent |

## 8. Features

### 8.1 Routes

| Route | Screen |
|---|---|
| `/` | Startup |
| `/dashboard` | Dashboard |
| `/invoice/new` | Draft, normal |
| `/invoice/copy/:invoiceId` | Draft, copy |
| `/invoice/refund/:invoiceId` | Draft, refund |
| `/receipt/:invoiceId` | Receipt |
| `/catalog` | Catalog hub |
| `/catalog/items` | Catalog list |
| `/catalog/items/filter` | Catalog filter |
| `/catalog/items/new`, `/catalog/items/:id` | Catalog item editor |
| `/invoices` | Invoice hub |
| `/invoices/list` | Invoice list |
| `/invoices/filter` | Invoice filter |
| `/settings` | Settings hub |
| `/settings/sdc` | SDC server |
| `/settings/sdc/esdc` | E-SDC address |
| `/settings/cashiers`, `/settings/cashiers/list` | Cashiers |
| `/settings/taxes` | Tax rates |
| `/settings/about` | About |
| `/scan` | Barcode scanner, mobile only |

### 8.2 Startup

1. Open the database and run schema migrations.
2. Load `sdc_configuration` and `app_settings`.
3. Show the environment logo, or the fallback logo for the certificate country.
4. Offline: show the no internet dialog. OK continues to the dashboard. The dialog is not dismissible by tapping outside.
5. Configured: run the startup tax refresh, then go to the dashboard.
6. Not configured: go to the dashboard, which asks for configuration.

No fixed 2 second delay.

### 8.3 Dashboard

- Header on the primary colour with the logo and one of three blocks.
  - V-SDC: UID, location name, change certificate button.
  - E-SDC: UID, location name when known, environment name.
  - Not configured: "not configured" text and a configure button.
- Four tiles: Invoice, Catalog, Invoices, Settings.
- The Invoice tile opens the draft when configured, else the not configured dialog.
- Android and iOS: back twice within 3 seconds exits and clears the session credentials. Desktop uses the window close button.
- No permission requests on this screen. Camera permission is requested when the scanner opens.

### 8.4 Draft

**Layout, top to bottom**: favourites strip, section header, action bar with three buttons (add from catalog, create item, scan), draft lines, empty state, reference number, reference time, buyer TIN, buyer cost center, invoice type, transaction type, payment type, invoice category for v4, the collapsible v4 block, reset button. A bottom bar shows the total and the sign button.

**Fields**

| Field | Limits | Visibility |
|---|---|---|
| Reference number | 50 characters, `A-Z a-z 0-9 -`, capitals keyboard | Always |
| Reference time | Date and time picker, 24 hour, reset action. Filled from the stored invoice in copy and refund mode | When the reference number is valid and not empty |
| Buyer TIN | 20 characters | Always |
| Buyer cost center | 50 characters | When buyer TIN is not empty |
| Invoice type, transaction type, payment type | Option sheet | Always |
| Invoice category | Option sheet | v4 |
| Date of supply, payment due date | Date picker with reset | v4 block |
| Document function | Single choice with "none" | v4 block |
| Credit note explanation, debit note explanation | 256 characters with counter | v4 block, by document function |
| Buyer name, buyer address, seller bank account, invoice note, project name | 256 characters with counter | v4 block |

**Lines**

- Add from catalog opens a searchable picker. Tapping an item toggles it on the draft.
- A favourite card toggles the same way.
- Create item opens the catalog item editor and adds the result.
- Scan looks up the barcode. A match adds the item. A second scan of an item already on the draft adds 1 to its quantity. No match opens the editor with the barcode filled in. An empty scan result is ignored.
- A line shows name, tax label chips, barcode, quantity with 3 decimals, and line total.
- Quantity is edited in a dialog: decimal input, up to 11 integer digits and 3 decimals, minimum 0.001.
- Remove asks for confirmation.
- A tax label chip is red when the label is not in the current tax rates.
- Price is not editable on a line.

**Copy mode.** The draft is filled from the invoice. Items, reference, buyer fields, types and payment are locked. Invoice type is `copy`. The picker, favourites and reset are hidden.

**Refund mode.** The draft is filled from the invoice. Transaction type is `refund` and locked. The reference is locked. Payment, buyer fields, quantities and line removal stay editable.

Both modes restore the v4 fields, because the new schema stores them.

**Credentials**

- PAC dialog: 6 boxes, letters and digits, obscured, uppercased, submits at 6 characters, paste action.
- PIN dialog: 4 boxes, digits 0 to 9, obscured, submits at 4 characters, paste action. It shows only when the E-SDC needs a PIN.

**Reset** asks for confirmation and clears the draft.

### 8.5 Receipt

- Toolbar: close, title, print, share on mobile, save PDF on desktop.
- Body: receipt text in the monospace font, QR image, footer text.
- The QR is a GIF image. It is hidden when it is missing or not a valid image.
- Close returns to the dashboard after copy or refund, else to the previous screen.
- The share text is the verification URL. The subject is the invoice number.

### 8.6 Receipt document parsing

`ReceiptDocument.parse(text)` is one pure function used by the screen and the PDF.

- Line endings are normalised. CRLF and LF both work.
- The delimiter is a line of 40 `=` characters.
- `footer` is the text after the last delimiter.
- `header` is the text before the first delimiter. Its first line is the title. Lines 2 to 6 are the company block and are centred. The rest is header detail.
- `body` is the text between the first and last delimiter, delimiters included.
- A text with no delimiter is one body section. Nothing is printed twice.
- A header with fewer than 6 lines is valid.

Sections are found by index. No section is found by text replacement.

### 8.7 PDF and printing

- Page width 174 pt by default, as the Android app. A print setting offers 57 mm and 80 mm rolls and A4, the sizes the accreditation questionnaire lists. Left and right margin 5 pt, height fitted to the content with a roll page format.
- Font ConsolaMono 7 pt, embedded.
- Order: title, company block centred, header detail, body, QR at 163 by 163 pt, footer.
- `printing` shows the system print dialog on every platform.
- The PDF is built in memory. Nothing is written to a cache directory unless the user shares or saves it.
- A golden test compares the PDF raster with a reference for three sample receipts.

### 8.8 Catalog

**Hub**: View items, Add item, Search items, Import, Export. View, Search and Export are disabled when the catalog is empty. All are disabled when the app is not configured.

**List**: cards with name, tax label chips, barcode, unit price, and actions delete, edit, favourite. Live search by name or barcode. The list keeps insertion order, newest first.

**Filter**: name contains, exact unit price, barcode contains, tax labels where the item has every selected label. The filter state lives in a controller scoped to the catalog routes and resets on leaving them.

**Editor**: fields and rules from section 5.4. The favourite star and save are in the toolbar. Save is enabled when the form is valid and, in edit mode, changed. Labels that are on the item but not in the current tax rates show in an "invalid tax labels" section and can be unchecked. Unit and item code show for v4.

**Export**

- The user picks CSV or JSON in a dialog, then a location in the native save dialog.
- CSV follows RFC 4180: UTF-8 with BOM, comma separator, quoted fields, CRLF line ends.
- CSV header is fixed English text: `EAN,Name,UnitPrice,TaxLabels,IsFavorite,Unit,ItemCode`. Tax labels are joined with `|` in one field.
- JSON is an envelope: `{"format":"taxcore-pos-catalog","version":2,"items":[...]}`, UTF-8 without BOM.

**Import**

- Import replaces the catalog after a confirmation. It runs in one transaction, so a failed import changes nothing.
- The reader accepts the new formats and the Android formats. The Android CSV has a localised header, an unquoted name, and tax labels in one quoted field with commas. The Android JSON is a bare array with `type: "Catalog"`.
- The format is detected from the content, not from the file extension. A leading BOM is skipped.
- Every row is validated with the catalog item rules. The result dialog reports the imported count and the skipped rows with line numbers.

### 8.9 Stored invoices

**Hub**: View invoices, Search invoices, Import, Export. Holding Export for 5 seconds starts export and clear. The hold cancels the normal tap.

**List**: cards with SDC time, invoice number, total, and actions refund, copy, view. Long press or right click copies the invoice number. Sort by SDC time descending or ascending. The list is lazy and paged from SQL.

**Filter**: time from and to, invoice number contains, buyer TIN contains, invoice type, transaction type. Time bounds are inclusive and compared in SQL.

**Export**

- JSON envelope `{"format":"taxcore-pos-invoices","version":2,"invoices":[...]}` with nested items, written as a stream.
- A file name is required.
- Export and clear deletes the invoices after the file is written, flushed and read back with a matching record count.

**Import**

- The reader accepts the new format and the Android format. The Android format is a bare array with the keys `id`, `date`, `rec`, `total`, `qrCode`, `message`, `invoiceNumber`, `RequestedBy`, `IC`, `InvoiceCounterExtension`, `VerificationUrl`, `SignedBy`, `ID`, `S`, `TotalCounter`, `TransactionTypeCounter`, `TaxGroupRevision`, `buyerTin`, `transactionType`, `paymentType`, `invoiceType`, `buyerCostCenter`, `invoiceItemsData`, `type`.
- Android key mapping: `id` is the receipt text, `ID` is the encrypted internal data, `S` is the signature, `IC` is the invoice counter, `invoiceItemsData` is a JSON string of catalog rows.
- Records are read as a stream and inserted in batches of 100 with progress.
- A record whose invoice number exists is skipped. The result reports imported and skipped counts.

### 8.10 Settings

| Entry | Behaviour |
|---|---|
| Taxes | Read only list of tax rates: label chip, category name, rate with `%` or the currency symbol |
| SDC server | Mode switch, V-SDC URL from the certificate, E-SDC UID, address, API URL and environment, configure action. For E-SDC it also shows make, model, software version, serial number, and the audit and storage warnings from the last status |
| Cashiers | Active cashier block, list with search by name or code, add, edit, delete. Code is at most 50 characters, the protocol limit for `cashier`. The first cashier becomes active. The active cashier cannot be deleted. Name and code are both required on add and edit. Code is unique |
| Language | English, French, Serbian (Latin), Serbian (BA). Applies at once without a restart |
| Protocol version | v3 or v4 |
| About | Logo, app name, country, version, build date, link to www.dti.rs |

### 8.11 Deliberate behaviour changes

Each item fixes a defect in the Android app. Everything not listed keeps its behaviour.

| Area | Android 4.0.0 | Rewrite |
|---|---|---|
| Payment amount | Unrounded sum of price times quantity | Sum of rounded line totals |
| Rounding | `BigDecimal(double)` | Exact decimal, half up |
| Required reference | Depends on which control the user touched | Derived from draft fields |
| Repeat barcode scan | Adds a duplicate line | Adds 1 to the quantity |
| Wire format | See section 7.9 | See section 7.9 |
| Startup tax refresh | V-SDC only, also when E-SDC is active | Active mode |
| Startup tax mapping | TIN OID passed as country | Country code |
| Certificate password | Stored before the PAC is checked | Stored after configuration succeeds |
| E-SDC address | Stored before the check | Stored after the check |
| Certificate lookup | Substring of the file name | Unique key |
| OID field match | Last character of the string | Field number |
| Mode switch warning | One direction only | Both directions |
| Receipt without a delimiter | PDF prints the text twice | Printed once |
| Copy or refund of a v4 invoice | v4 fields lost | v4 fields restored |
| Catalog name uniqueness | Create only, case sensitive | Create and edit, case insensitive |
| Catalog CSV | No quoting, localised header | RFC 4180, fixed header |
| Catalog import failure | Can leave an empty catalog | Transaction, no change |
| Cashier edit | Can save an empty field | Both fields required |
| Cashier delete | By code, removes duplicates together | By id |
| Invoice filter time | Exclusive bounds, bad dates treated as now | Inclusive bounds in SQL |
| Export and clear | Also opens the normal export dialog. Deletes without a check | One flow. Verified before delete |
| Share subject | Reads a value that is never written | Invoice number |
| Dashboard permissions | Requests storage and camera at every launch | Camera on first scan |
| Decimal input filter | Blocks valid edits | Formatter validates the whole value |

## 9. Design system

The look stays the same. Colours, sizes and spacings are taken from the Android resources. Widgets are rebuilt as a hierarchy.

### 9.1 Tokens

**Colours**

| Token | Hex | Android name | Use |
|---|---|---|---|
| `primary` | `#3F51B5` | `primary` | App bars, dashboard header, PIN text |
| `primaryDark` | `#303F9F` | `primaryDark` | Icon tint on tiles and cards, strokes |
| `primaryLight` | `#C5CAE9` | `primaryLight` | Dividers inside cards |
| `accent` | `#FFC107` | `accent` | Favourite star, checked icon, save button |
| `amount` | `#FF5722` | `colorRed` | Money amounts, delete icon |
| `invalidLabel` | `#FF867C` | `colorRedis` | Chip for an unknown tax label |
| `disabled` | `#BDBDBD` | `disabled`, `colorDisabled` | Disabled text and icons, dashed border |
| `divider` | `#EEEEEE` | `color_view_line` | List dividers, bottom bar background |
| `sectionHeader` | `#EEEEED` | literal | Section header strip |
| `surfaceMuted` | `#EAE9E9` | `colorChecked` | E-SDC form background |
| `splashBackground` | `#DDDDDD` | `colorGray` | Startup background |
| `pinBorder`, `pinBorderFocused`, `pinBorderSelected` | `#C5CAE9`, `#3F51B5`, `#E91E63` | `line_*` | PIN boxes |
| `disabledOverlay` | `#90EEEEEE` | literal | Disabled hub card |
| `onPrimary` | `#FFFFFF` | `colorWhite` | Text and icons on primary |

The Ping button uses `primary`. The one-off `#137DEE` is dropped.

**Spacing**: 4, 5, 8, 10, 12, 16, 18, 24, 30 logical pixels, named `xxs` to `xxl`. Screen padding 18. Card content padding 12. Card margin 5.

**Radii**: 15 for tiles and hub cards, 10 for list cards and buttons, 5 for draft and picker cards, 4 for PIN boxes and the dashed border, 2 for the sheet handle.

**Sizes**: dashboard tile 160 by 160 with margin 12, tile icon 70, hub card height 80, hub icon 50, action icon 24, favourite card 255 by 125, picker and cashier card height 120, QR 300, collapsing bar height 150, bottom bar scroll inset 60.

**Elevation**: app bars 0, section header 1, bottom bar 5, cards at the Material default.

**Typography**: Roboto for the UI and ConsolaMono for receipts.

| Style | Size | Weight | Use |
|---|---|---|---|
| `caption` | 12 | Regular | Header captions |
| `label` | 14 | Regular | Field labels, section headers in capitals |
| `body` | 16 | Regular | Inputs, values |
| `value` | 18 | Regular | Header values, list values, option rows |
| `toolbarTitle` | 18 | Bold | App bar title |
| `cardTitle` | 22 | Regular | Card titles |
| `tileLabel` | 24 | Regular, capitals | Tile and hub card labels |
| `emptyTitle` | 34 | Regular | "No results" |
| `receipt` | 13 | Regular, ConsolaMono | Receipt preview |

### 9.2 Theme

- Material 3 with a fixed `ColorScheme` built from the tokens, not from a seed. Component themes set shapes, elevations and paddings to the values above. Material 2 is on a removal path in Flutter, so the theme does not use it.
- `AppColors`, `AppSpacing` and `AppRadii` are `ThemeExtension` classes. Widgets read tokens from the theme. A hex literal or a bare number in a feature widget fails review.
- Text fields are filled, as on Android. The catalog picker search field is outlined.
- Light theme only.
- Icons: the 64 Android vectors are exported to SVG once and shipped as an icon font or SVG assets. Template leftovers and unused icons are dropped.

### 9.3 Widget hierarchy

Four levels. A level uses only the levels below it.

**Atoms** have no state and no feature knowledge.

`AppIcon`, `AppText`, `PrimaryButton`, `TextActionButton`, `OutlinedActionButton`, `IconActionButton`, `AppTextField`, `PinBox`, `TaxLabelChip`, `AppDivider`, `AppCard`, `LoadingIndicator`, `DragHandle`, `DashedBox`.

**Molecules** combine atoms into one control.

| Molecule | Replaces |
|---|---|
| `LabeledSelectField` | The label above a dropdown button, used 7 times on the draft |
| `DateSelectField`, `DateTimeSelectField` | Date and reference time pseudo fields |
| `CountedTextField` | Inputs with a counter and an error |
| `DecimalField` | Price and quantity inputs with a whole value formatter |
| `PinCodeField(length, obscure, charset)` | Three PinView layouts |
| `Ipv4Field` | Four octet boxes with auto advance |
| `SectionHeader` | The grey capitals strip |
| `CaptionValue` | Caption over value on the dashboard header |
| `OptionRow` | Icon and label row in option sheets |
| `TaxCheckRow` | Chip, name and rate, checkbox |
| `CardActionBar` | Divider and equal width icon buttons under a card |
| `EmptyState` | Dashed box with grey text |
| `NoResults` | Title, message, try again button |
| `SearchField` | Outlined search with a clear action |

**Organisms** are feature independent sections built from molecules.

| Organism | Use |
|---|---|
| `DashboardTile` | Dashboard |
| `HubCard(icon, label, enabled, onTap)` | Catalog, invoices, settings and cashier hubs |
| `ActionListCard` | Catalog, invoice and cashier cards |
| `SelectableCard` | Favourite and picker cards with a checked state |
| `OptionSheet<T>` | Invoice type, transaction type, payment type, category, document function |
| `CredentialDialog` | PAC, PIN, certificate password with paste and auto submit |
| `ConfirmDialog`, `MessageDialog`, `LoadingDialog`, `ProgressDialog`, `InputDialog` | All dialogs |
| `TotalBar` | Draft bottom bar |
| `ReceiptView` | Receipt text, QR, footer |
| `AppToolbar`, `CollapsingHubBar` | App bars |

**Feature widgets** live in a feature's `presentation` folder and bind organisms to data. Examples for the draft: `FavouritesStrip`, `DraftActionBar`, `DraftLineList`, `DraftLineCard`, `ReferenceSection`, `BuyerSection`, `InvoiceTypeSection`, `V4FieldsSection`, `DraftTotalBar`, `CatalogPickerSheet`, `QuantityDialog`.

### 9.4 Widget rules

- A screen widget composes sections and holds no logic. `DraftScreen` lists the feature widgets above and nothing else.
- A widget that reads data watches its own provider. A widget that changes data calls its own controller. A widget that only displays takes values through its constructor.
- No private `_buildX` methods. A part of a build method that deserves a name becomes a widget class.
- A `build` method over about 50 lines is split.
- Atoms and molecules take values and callbacks. They never import a feature.
- Every atom, molecule and organism has a widget test, and the organisms have golden tests in English at phone and desktop sizes.
- A widget catalog page, available in debug builds, shows every atom, molecule and organism in its states.

### 9.5 Responsive layout

Breakpoints by window width: compact below 600, medium 600 to 839, expanded 840 and above.

| Screen | Compact | Medium and expanded |
|---|---|---|
| All | Same layout as Android | Content width capped at 720, centred, except where noted |
| Dashboard | Header and 2 by 2 tiles | Header and four tiles in a row |
| Hubs | One column of cards | Two columns |
| Catalog and invoice lists | One column | Grid of 2 or 3 columns |
| Draft | One column, picker as a bottom sheet | Two panes. Left pane has the picker with search and favourites. Right pane has lines, form and total bar |
| Option sheets | Bottom sheet | Popup menu anchored to the field |
| Receipt | Full screen | Dialog 420 wide with the same toolbar |
| Dialogs | Material dialog | Same, maximum width 560 |

Phones stay locked to portrait. Tablets and desktops rotate and resize. The minimum window size on desktop is 480 by 640.

## 10. Platform support

### 10.1 Adapters

Each adapter is an abstract class in `core/platform` with one implementation per platform group. Result types are shared. Feature code sees only the abstract class.

| Adapter | Android and iOS | Windows, macOS, Linux |
|---|---|---|
| `BarcodeScanner` | Camera with `mobile_scanner` | USB scanner as keyboard input, section 10.3 |
| `ReceiptPrinter` | System print dialog | System print dialog |
| `FileExchange` | System document picker | Native open and save dialogs |
| `ReceiptSharer` | Share sheet with the PDF | Save PDF dialog |
| `SecretStore` | Keystore, Keychain | DPAPI, Keychain, libsecret |

### 10.2 Platform matrix

| Capability | Android | iOS | Windows | macOS | Linux |
|---|---|---|---|---|---|
| Minimum version | 7.0, API 24 | 15 | 10 | 11 | Ubuntu 22.04 |
| V-SDC with client certificate | Yes | Yes | Yes | Yes | Yes |
| E-SDC over LAN HTTP | Cleartext flag | Local networking exception, local network prompt | Yes | Network client entitlement | Yes |
| Camera scan | Yes | Yes | No | No | No |
| USB scanner | Yes | Yes | Yes | Yes | Yes |
| Print | Yes | Yes | Yes | Print entitlement | CUPS |
| Secure storage | Yes | Yes | Yes | Keychain entitlement | Needs a secret service such as GNOME Keyring |
| Data from the Android app | Import file | Import file | Import file | Import file | Import file |

### 10.3 Desktop input

- Every action is reachable by keyboard. Focus order follows the visual order.
- Shortcuts: new invoice `Ctrl+N`, focus item search `Ctrl+F`, sign `Ctrl+Enter`, print `Ctrl+P`, close or back `Esc`. macOS uses `Cmd`.
- A USB scanner types the code and sends Enter. On the draft screen, a burst of at least 8 digits that ends with Enter within 100 ms and arrives outside a text field is treated as a scan.
- Right click on an invoice card opens a menu with copy number, view, copy and refund.
- Hover and focus states are visible on all tappable widgets.
- One app window. A second launch focuses the first on Windows and Linux.

### 10.4 Localisation

- The 428 keys in `strings.xml` are converted to ARB files by a script. Keys become camelCase. Format arguments become named placeholders.
- Locales: `en`, `fr`, `sr` with Latin script, `bs`.
- The app name is set per flavour in the build configuration and is not a locale string. This removes the Android case where a locale string overrides the flavour name.
- The six invoice category codes and the protocol version names are constants.
- Number display uses `intl` with the app locale. Wire and file formats always use `.` as the decimal separator.

## 11. Security

- Secrets are stored as described in section 6.5.
- PIN, PAC and the certificate password are never logged, never sent to the error reporter, and never written to the database.
- HTTP logging is on in debug builds and redacts the `PAC` header and the PIN body.
- The certificate download accepts `https://` URLs and validates the server certificate with the system trust store.
- V-SDC calls do not validate the server certificate, decision D4. The client certificate and the PAC authenticate the POS to the server. Nothing authenticates the server to the POS, so a party on the network path that completes the handshake can read the PAC and the invoice data. Phase 0 records which V-SDC environments have a certificate that chains to a public root, so validation can be turned on later.
- The PKCS12 blob in the database is password protected. The password is in the platform secure store.
- The database is not encrypted at rest in the first release. It holds invoices, the catalog and certificates that are password protected. Decision D8 covers SQLCipher.
- OS backup is disabled for app data on Android and iOS.
- Release builds are obfuscated with `--obfuscate --split-debug-info`.

## 12. Data transfer from the Android app

The Flutter app ships under a new application id, decision D1. It installs next to the Android app and shares no storage with it. It contains no Realm code. Data moves through files.

Signed invoices are fiscal records, so the transfer steps are part of the release.

### 12.1 User steps

1. In the Android app, finish or discard any sign with an unknown outcome. A pending request id cannot be transferred.
2. In the Android app, export the invoices to JSON and the catalog to JSON.
3. In the Flutter app, configure the SDC. For V-SDC, download the certificate again or use a new download link, then enter the password and the PAC.
4. In the Flutter app, import the invoice file and the catalog file.
5. Add the cashiers again. The Android app has no cashier export.
6. Compare the invoice count that the import reports with the Android invoice list.

The first launch of the Flutter app shows these steps on a "Moving from the previous app" page. The page is also reachable from Settings.

A final Android release, 4.0.x, adds a notice on its dashboard that names the new app and links to the same steps. The Android app stays installable until the transfer period ends.

### 12.2 What transfers

| Data | Transfers | How |
|---|---|---|
| Invoices | Yes | Android invoice JSON export |
| Catalog items, favourites, tax labels | Yes | Android catalog JSON export. CSV loses unit and item code |
| Tax rates | Not needed | Fetched from the SDC on configuration |
| Cashiers | No | Entered again |
| Certificates and passwords | No | Downloaded and entered again |
| SDC configuration, PAC, language, protocol version | No | Set again |
| Pending sign request | No | Resolved in the Android app first |

### 12.3 Mapping of the Android files

| Android field | New column |
|---|---|
| Invoice `id` | `receipt_text` |
| Invoice `ID` | `encrypted_internal_data` |
| Invoice `S` | `signature` |
| Invoice `IC` | `invoice_counter` |
| Invoice `date` | `sdc_time` |
| Invoice `qrCode` | `qr_code`, Base64 decoded |
| Invoice `total` | `total_minor`, rounded half up |
| Invoice `invoiceItemsData` | `invoice_items` and labels. The value is a JSON string of catalog rows. Line total is price times quantity, rounded half up |
| Invoice `message`, `RequestedBy`, `SignedBy`, `VerificationUrl`, counters, type fields, buyer fields | Columns of the same meaning |
| Catalog `uuid` | `id` |
| Catalog `price` | `unit_price_minor`, rounded half up |
| Catalog `tax[].code` | `catalog_item_tax_labels.label`. Name, rate and value are ignored |
| Catalog `barcode`, `unit`, `itemCode`, `isFavorite` | Columns of the same meaning. Empty text becomes null |
| Catalog `quantity`, `type`, `isSelected` | Ignored |

Imported invoices get `origin` `imported`. A duplicate invoice number is skipped. A catalog item whose name already exists in the file gets a numeric suffix, because the Android app allows duplicate names.

### 12.4 Verification

- Export files from Android 3.5.2 and 4.0.0, with v3 and v4 invoices, are fixtures in Dart unit tests. Record counts and a sample of fields are checked.
- A file with 50,000 invoices imports within the memory target in section 13.3.
- The transfer steps are run by hand on a device with real data before the release.

## 13. Quality

### 13.1 Tests

| Level | Scope |
|---|---|
| Unit, domain | Money, quantity, validators, tax excluded calculator, same sale check, receipt parser, request builder, error parser, failure classification. The four Android test files are ported first |
| Unit, data | DAOs on an in memory database, schema migration tests, DTO JSON round trips against recorded SDC responses, file codecs with Android fixtures |
| Use case | `SignInvoice` against a fake SDC for every row of the result table in section 7.8, `ConfigureSdc` for both modes |
| Widget | Every design system widget, every screen with fake providers |
| Golden | Organisms and key screens at 390 by 844 and 1280 by 800, receipt PDF |
| Integration | Configure, create item, sign, print preview, copy, refund, export, import, against a mock SDC server on Android, Windows and macOS |
| Manual | Signing against the TaxCore sandbox with V-SDC and with an E-SDC device, v3 and v4, on each platform before a release |

The request builder has a contract test. For a set of drafts, the JSON body is validated against a JSON schema written from the request models in the protocol documentation, for v3 and v4. A second test compares the body with one recorded from Android 4.0.0 and allows only the differences in section 7.9.

### 13.2 Checks

Every pull request runs these commands and all must pass.

```
dart format --output=none --set-exit-if-changed .
flutter analyze
dart run custom_lint
flutter test
```

Lints: `flutter_lints` plus `riverpod_lint` and the layer import rules. No `// ignore` without a reason on the same line.

### 13.3 Performance targets

- Cold start to dashboard under 2 seconds on a 2019 mid range Android phone when configured and online status is known.
- Invoice list scrolls at 60 frames per second with 50,000 invoices.
- Catalog search returns within 100 ms with 10,000 items.
- Export of 50,000 invoices uses under 100 MB of memory.

## 14. Build and release

- New repository for the Flutter app, decision D2. This repository stays for Android 4.0.x fixes and the transfer notice release.
- Flavours `taxcore` and `purs` through Flutter flavours and `--dart-define-from-file`. A flavour sets the app name, application id suffix where needed, icon and error reporting key.
- Version `major.minor.patch+build`. The build number is the CI run number. The first Flutter release is 5.0.0.
- Signing keys and service files come from CI secrets. Nothing secret is committed.

| Platform | Artefact | Channel |
|---|---|---|
| Android | APK and AAB | Firebase App Distribution, Google Play |
| iOS | IPA | TestFlight, App Store |
| Windows | MSIX, signed | GitHub release |
| macOS | DMG, signed and notarised | GitHub release |
| Linux | AppImage and deb | GitHub release |

CI on GitHub Actions: checks on every pull request, then a build matrix on `main` and on tags. Release notes come from `CHANGELOG.md`, as today.

## 15. Risks

| Id | Risk | Mitigation |
|---|---|---|
| R1 | Dart has no mature PKCS12 parser. `SecurityContext` can use a PKCS12 for TLS, but reading the leaf certificate and its extensions needs a parser. Older TaxCore PKCS12 files use legacy encryption that BoringSSL may reject. Android 3.4.0 added a MAC fallback for this | Phase 0 spike with real sandbox certificates on all five platforms. Fallback 1: a small Dart PKCS12 reader on `pointycastle` and `asn1lib`. Fallback 2: a native helper per platform |
| R2 | V-SDC traffic can be intercepted, because the server certificate is not validated, decision D4 | Acceptance is isolated in `SdcTransport`. Phase 0 records which environments could be validated |
| R3 | An SDC accepts the Android request form and rejects the documented form, for example the enum names or the missing `hash`. E-SDC devices come from several vendors | Phase 0 signs with the documented form on the sandbox V-SDC and on each E-SDC model in use. A row in section 7.9 that fails goes back to the Android form |
| R4 | Users move to the new app without exporting, and their invoices stay in the Android app | Transfer page on first launch, notice in a final Android release, Android app stays installable |
| R5 | Desktop printing to 58 mm receipt printers differs by driver | Test with two common printer models on Windows in phase 5. The roll page format and margins are settings if needed |
| R6 | Linux has no secret service on minimal installs | Detect at startup and show an install hint |
| R7 | ConsolaMono licence for redistribution on new platforms | Check the licence in phase 0. Replace with a metric compatible open font if needed |

## 16. Decisions

D1 to D4 were confirmed on 2026-12-05. D6 and D7 were settled by the protocol documentation. The others have a recommended default, used in this document.

| Id | Decision | Recommended |
|---|---|---|
| D1 | Application id on Android | Confirmed. New application id, set in phase 0. Data moves by file export and import, section 12 |
| D2 | Repository | Confirmed. New repository |
| D3 | Error reporting | Confirmed. Sentry on all five platforms |
| D4 | V-SDC server trust | Confirmed. Accept any server certificate and host name, as Android does |
| D5 | `invoiceNumber` request field | Accreditation id, slash, app version, as the POS number article defines. The accreditation id per flavour is needed from DTI |
| D6 | `referentDocumentDT` format | Settled. ISO 8601 local date and time |
| D7 | E-SDC PIN call | Settled. Once, then when the E-SDC asks for it |
| D8 | Database encryption | None in the first release |
| D9 | iOS release | Build and test from phase 1. Store release with the Android release |
| D10 | `Advance` invoice type | Not in the first release. The Android app does not have it, and its reference rules differ by jurisdiction |
| D11 | Additional fields specification from TaxCore.API | Not in the first release. The v4 block uses the well known keys |

## 17. Delivery phases

Each phase ends with the checks in section 13.2 passing and its acceptance list done.

### Phase 0, foundations and spikes

- [ ] Project created with flavours, lints, CI checks on all five platforms.
- [ ] Spike R1: open a sandbox PKCS12, read extensions, complete a mutual TLS `status` call on five platforms.
- [ ] Spike R3: sign a v3 and a v4 invoice from a Dart script in the documented form, on the sandbox V-SDC and on an E-SDC device. Check every row of section 7.9, and both PIN body forms.
- [ ] Record SDC responses as test fixtures.
- [ ] New application id and bundle ids chosen.
- [ ] Accreditation id per flavour obtained.
- [ ] Decisions D5 and D8 to D11 confirmed.

### Phase 1, core

- [ ] Design tokens, theme, atoms, molecules, organisms, widget catalog page, golden tests.
- [ ] Drift schema version 1 with DAO tests.
- [ ] Domain value types and rules with the ported tests.
- [ ] ARB files generated for four locales.
- [ ] Router, app shell, error reporting.

### Phase 2, configuration

- [ ] SDC client, transports, error mapping.
- [ ] Certificate download, import, parsing.
- [ ] `ConfigureSdc` for V-SDC and E-SDC, mode switch, protocol version.
- [ ] Startup, dashboard, settings hub, SDC server screens, tax rates, about, language.

### Phase 3, catalog and cashiers

- [ ] Catalog hub, list, search, filter, editor.
- [ ] Catalog import and export with Android fixtures.
- [ ] Cashiers.

### Phase 4, invoicing

- [ ] Draft screen for v3 and v4, picker, favourites, quantity dialog.
- [ ] Request builder with the contract test.
- [ ] `SignInvoice` with recovery and the use case tests.
- [ ] Receipt screen, PDF, print, share.
- [ ] Camera scanner on mobile.

### Phase 5, stored invoices and desktop

- [ ] Invoice hub, list, filter, copy, refund.
- [ ] Invoice import and export, export and clear.
- [ ] Expanded layouts, shortcuts, USB scanner, right click menus.
- [ ] Printer tests on Windows.

### Phase 6, transfer and release

- [ ] Transfer page in the Flutter app and import tests with Android 3.5.2 and 4.0.0 fixtures.
- [ ] Final Android release with the transfer notice.
- [ ] Integration tests on Android, Windows and macOS.
- [ ] Installers and signing for all platforms.
- [ ] Sandbox sign off for V-SDC and E-SDC, v3 and v4, on each platform.
- [ ] Parity review against section 8 and the change list in section 8.11.

## 18. Acceptance criteria

- Every feature in section 3.1 works on Android, iOS, Windows, macOS and Linux, within the limits of the matrix in section 10.2.
- An Android user who follows the steps in section 12.1 has the same invoices and catalog in the Flutter app, with matching counts.
- A request built by the Flutter app validates against the documented request model for v3 and v4, and differs from the Android 4.0.0 request only as section 7.9 lists.
- V-SDC and E-SDC signing pass on the sandbox for Normal, Proforma, Copy and Training, Sale and Refund, in v3 and v4.
- No file under `presentation` imports Drift or Dio. No file under `domain` imports Flutter. CI enforces both.
- No screen widget exceeds 150 lines. No widget file in a feature contains a colour literal.
- All checks in section 13.2 pass. The tests in section 13.1 exist and pass.
- The performance targets in section 13.3 are met on the reference devices.
