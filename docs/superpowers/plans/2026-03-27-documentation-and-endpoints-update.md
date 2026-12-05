# Documentation & Endpoint Reference Update — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Bring all project documentation in sync with the actual v3 codebase — accurate API references, up-to-date architecture descriptions, and KDoc on public API surfaces.

**Architecture:** Documentation-only changes. No runtime behavior changes. Four standalone doc files (README.md, CLAUDE.md, CHANGELOG.md, docs/api-reference.md) plus KDoc additions to 19 source files across the API, models, params, and local-manager layers.

**Tech Stack:** Markdown, Kotlin KDoc, Gradle (for build verification only)

---

## File Map

| Action | File | Responsibility |
|--------|------|---------------|
| Modify | `README.md` | Full project overview for developers and contributors |
| Modify | `CLAUDE.md` | Claude Code project memory — accurate endpoints, architecture, models |
| Modify | `CHANGELOG.md` | Add missing 3.5.1 entries (PrefService refactor, Crashlytics) |
| Create | `docs/api-reference.md` | Comprehensive API reference — single source of truth for all endpoints |
| Modify | `app/src/main/java/online/taxcore/pos/data/api/ApiService.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/api/ApiServiceESDC.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/api/ApiFileService.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/api/APIClient.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/models/InvoiceResponse.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/models/StatusResponse.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/models/EnvResponse.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/models/ErrorResponse.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/models/CertData.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/models/EnvData.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/models/Item.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/models/InvoiceItem.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/models/TaxItem.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/params/InvoiceRequest.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/local/CatalogManager.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/local/InvoiceManager.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/local/JournalManager.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/local/TaxesManager.kt` | KDoc |
| Modify | `app/src/main/java/online/taxcore/pos/data/local/CertManager.kt` | KDoc |

---

### Task 1: Create `docs/api-reference.md`

This is the source of truth — all other docs reference it.

**Files:**
- Create: `docs/api-reference.md`

- [ ] **Step 1: Create the API reference document**

```markdown
# TaxCore Mobile POS — API Reference

All endpoints use the `api/v3/` prefix. Two integration paths exist: **VSDC** (certificate-authenticated) and **ESDC** (unauthenticated alternative). A **File Service** handles dynamic URL downloads.

---

## Authentication

### VSDC (ApiService)
- **Client certificate**: TLS mutual authentication via `ClientAuthority` / `TrustAuthority`
- **PAC header**: Every request includes a `PAC` header with the PAC value from app configuration
- **Content-Type**: `application/json`

### ESDC (ApiServiceESDC)
- **No client certificate required**
- **No PAC header** — requests are unauthenticated at the HTTP level
- **Content-Type**: `application/json` (except `POST /api/v3/pin`)

---

## VSDC API — `ApiService`

Retrofit service: `online.taxcore.pos.data.api.ApiService`
Client factory: `APIClient.vsdc(clientAuthority)`

### POST `/api/v3/invoices`

Submit an invoice to the tax authority.

| Parameter | Location | Type | Required |
|-----------|----------|------|----------|
| PAC | Header | String | Yes |
| body | Body | `InvoiceRequest` | Yes |

**Response:** `InvoiceResponse`
**Error:** `ErrorResponse` (`Message`, `MessageDetails`)

### GET `/api/v3/status`

Fetch current tax rates and system status.

| Parameter | Location | Type | Required |
|-----------|----------|------|----------|
| PAC | Header | String | Yes |

**Response:** `StatusResponse`

### GET `/api/v3/environment-parameters`

Fetch environment configuration (organization, endpoints, timezone, logo).

| Parameter | Location | Type | Required |
|-----------|----------|------|----------|
| PAC | Header | String | Yes |

**Response:** `EnvResponse`

---

## ESDC API — `ApiServiceESDC`

Retrofit service: `online.taxcore.pos.data.api.ApiServiceESDC`
Client factory: `APIClient.esdc(url)`

### POST `/api/v3/invoices`

Submit an invoice via ESDC.

| Parameter | Location | Type | Required |
|-----------|----------|------|----------|
| body | Body | `InvoiceRequest` | Yes |

**Response:** `InvoiceResponse`

### POST `/api/v3/pin`

Verify a PIN code.

| Parameter | Location | Type | Required |
|-----------|----------|------|----------|
| body | Body | `String` | Yes |

**Response:** `String`

### GET `/api/v3/status`

Fetch tax rates and system status.

**Response:** `StatusResponse`

### GET `/api/v3/environment-parameters`

Fetch environment configuration.

**Response:** `EnvResponse`

### GET `/api/v3/attention`

Check for attention/alert messages from the ESDC.

**Response:** `ResponseBody` (raw)

---

## File Service — `ApiFileService`

Retrofit service: `online.taxcore.pos.data.api.ApiFileService`
Client factory: `APIClient.core(baseUrl)`

### GET `{dynamic URL}`

Download a file (certificates, configuration files) from a fully-qualified URL.

| Parameter | Location | Type | Required |
|-----------|----------|------|----------|
| fileUrl | @Url | String | Yes |

**Response:** `ResponseBody` (raw bytes)

---

## Data Models

### Request Models

#### `InvoiceRequest` (`data/params/InvoiceRequest.kt`)

| Field | Type | Description |
|-------|------|-------------|
| `cashier` | `String?` | Cashier identifier |
| `buyerId` | `String?` | Buyer TIN |
| `buyerCostCenterId` | `String?` | Buyer cost center identifier |
| `invoiceType` | `String` | Invoice type (Normal, Proforma, Copy, Training) |
| `transactionType` | `String?` | Transaction type (Sale, Refund) |
| `paymentType` | `String` | Primary payment type |
| `payment` | `List<PaymentItem>` | Split payment items |
| `invoiceNumber` | `String?` | Reference invoice number (for refunds) |
| `referentDocumentNumber` | `String?` | Referenced document number |
| `referentDocumentDT` | `String?` | Referenced document datetime |
| `items` | `List<Item>` | Line items |
| `hash` | `String?` | Request hash |

#### `PaymentItem` (`data/params/InvoiceRequest.kt`)

| Field | Type | Description |
|-------|------|-------------|
| `amount` | `Double` | Payment amount |
| `paymentType` | `String` | Payment method type |

#### `Item` (`data/models/Item.kt`)

| Field | Type | Description |
|-------|------|-------------|
| `name` | `String` | Item name |
| `gtin` | `String?` | Barcode / GTIN |
| `quantity` | `Double` | Quantity (3 decimal places) |
| `labels` | `List<String>` | Applied tax labels |
| `unitPrice` | `Double` | Unit price |
| `totalAmount` | `Double` | Total = quantity x unitPrice |

### Response Models

#### `InvoiceResponse` (`data/models/InvoiceResponse.kt`)

| Field | Type | Description |
|-------|------|-------------|
| `requestedBy` | `String?` | Requesting entity |
| `sdcDateTime` | `String?` | SDC server datetime |
| `invoiceCounter` | `String?` | Invoice counter value |
| `taxItems` | `List<TaxItem>` | Calculated tax breakdown |
| `invoiceCounterExtension` | `String?` | Counter extension |
| `invoiceNumber` | `String?` | Assigned invoice number |
| `verificationUrl` | `String` | Fiscal verification URL |
| `verificationQRCode` | `String?` | QR code data for verification |
| `journal` | `String?` | Journal identifier |
| `messages` | `String?` | Server messages |
| `signedBy` | `String?` | Signing authority |
| `encryptedInternalData` | `String?` | Encrypted internal data |
| `signature` | `String?` | Digital signature |
| `totalCounter` | `Int` | Running total counter |
| `transactionTypeCounter` | `Int?` | Counter per transaction type |
| `totalAmount` | `Double` | Invoice total amount |
| `taxGroupRevision` | `Int?` | Tax group revision number |
| `items` | `List<InvoiceItem>` | Returned line items |
| `businessName` | `String` | Taxpayer business name |
| `tin` | `String` | Taxpayer identification number |
| `locationName` | `String` | Business location name |
| `address` | `String` | Business address |
| `district` | `String` | Business district |
| `mrc` | `String` | Machine-readable code |

#### `StatusResponse` (`data/models/StatusResponse.kt`)

| Field | Type | Description |
|-------|------|-------------|
| `sdcDateTime` | `String` | SDC server datetime |
| `supportedLanguages` | `List<String>` | Supported language codes |
| `uid` | `String` | Unique device identifier |
| `taxCoreApi` | `String` | TaxCore API endpoint URL |
| `allTaxRates` | `List<CurrentTaxRate>` | All tax rate versions |
| `currentTaxRates` | `CurrentTaxRate?` | Currently active tax rates |
| `gsc` | `List<String>` | General status codes (codes starting with "2" indicate errors) |

**Methods:**
- `getTaxLabels(countryCode)` — Extracts tax labels from `currentTaxRates`, formatting rate values as `%` (percentage) or currency symbol (amount-per-quantity, categoryType `"2"`)
- `hasErrors()` — Returns `true` if any GSC code starts with `"2"`

#### `EnvResponse` (`data/models/EnvResponse.kt`)

| Field | Type | Description |
|-------|------|-------------|
| `organizationName` | `String` | Tax authority organization name |
| `serverTimeZone` | `String` | Server timezone |
| `street` | `String` | Organization street address |
| `city` | `String` | Organization city |
| `country` | `String` | Country code |
| `endpoints` | `Endpoints` | Service endpoint URLs |
| `environmentName` | `String` | Environment name (e.g., production, sandbox) |
| `logo` | `String` | Organization logo URL |
| `ntpServer` | `String` | NTP server address |
| `supportedLanguages` | `List<String>` | Supported language codes |

#### `Endpoints` (nested in `EnvResponse.kt`)

| Field | Type | Description |
|-------|------|-------------|
| `taxpayerAdminPortal` | `String` | Taxpayer admin portal URL |
| `taxCoreApi` | `String` | TaxCore API base URL |
| `vsdc` | `String` | VSDC endpoint URL |
| `root` | `String` | Root endpoint URL |

#### `ErrorResponse` (`data/models/ErrorResponse.kt`)

| Field | JSON Key | Type | Description |
|-------|----------|------|-------------|
| `message` | `Message` | `String?` | Error message |
| `description` | `MessageDetails` | `String?` | Detailed error description |

### Supporting Models

#### `InvoiceItem` (`data/models/InvoiceItem.kt`)

| Field | Type | Description |
|-------|------|-------------|
| `itemId` | `String?` | Item identifier |
| `invoiceId` | `String?` | Parent invoice identifier |
| `barcode` | `String?` | Item barcode |
| `name` | `String?` | Item name |
| `quantity` | `Double?` | Quantity |
| `unitPrice` | `Double?` | Unit price |
| `totalAmount` | `Double?` | Line total |
| `taxLabels` | `List<String>` | Applied tax labels |

#### `TaxItem` (`data/models/TaxItem.kt`)

| Field | Type | Description |
|-------|------|-------------|
| `label` | `String` | Tax label code (e.g., "A", "B") |
| `rate` | `Double` | Tax rate value |
| `name` | `String` | Tax category name |
| `value` | `String` | Display suffix — `%` for percentage or currency symbol for amount-per-quantity |

#### `CertData` (`data/models/CertData.kt`)

| Field | Type | Description |
|-------|------|-------------|
| `subject` | `String` | X.509 certificate subject DN |
| `tinOid` | `String` | TIN OID extracted from certificate |
| `countryName` | `String` | Country derived from TIN OID |
| `vsdcEndpoint` | `String` | VSDC endpoint extracted from certificate |

**Computed properties:** `commonName`, `serialNumber`, `organisationUnit`, `organisationName` — parsed from the subject DN string.

**Factory:** `CertData.extract(cert: X509Certificate)` — extracts all fields from an X.509 certificate.

#### `EnvData` (`data/models/EnvData.kt`)

| Field | Type | Description |
|-------|------|-------------|
| `uid` | `String` | Environment unique identifier |
| `name` | `String` | Environment display name |
| `esdcEnvName` | `String` | ESDC environment name |
| `esdcEndpoint` | `String` | ESDC base endpoint |
| `esdcApiEndpoint` | `String` | ESDC API endpoint |
| `apiEndpoint` | `String` | TaxCore API endpoint |
| `country` | `String` | Country code |
| `logo` | `String` | Logo URL |

#### `CurrentTaxRate` (`data/models/StatusResponse.kt`)

| Field | Type | Description |
|-------|------|-------------|
| `validFrom` | `String` | Date from which rates are valid |
| `groupId` | `Number?` | Tax group identifier |
| `taxCategories` | `List<TaxCategory2>` | Tax categories in this group |

#### `TaxCategory2` (`data/models/StatusResponse.kt`)

| Field | Type | Description |
|-------|------|-------------|
| `name` | `String` | Category name |
| `categoryType` | `String` | Type: `"1"` = percentage, `"2"` = amount per quantity |
| `taxRates` | `List<TaxRate2>` | Rates within this category |
| `orderId` | `Number` | Display order |

#### `TaxRate2` (`data/models/StatusResponse.kt`)

| Field | Type | Description |
|-------|------|-------------|
| `rate` | `Double` | Tax rate value |
| `label` | `String` | Tax label code |
```

- [ ] **Step 2: Commit**

```bash
git add docs/api-reference.md
git commit -m "Add comprehensive API reference documentation for all v3 endpoints"
```

---

### Task 2: Update `CLAUDE.md`

**Files:**
- Modify: `CLAUDE.md`

- [ ] **Step 1: Fix Retrofit version (currently says 3.0.0, actual is 2.9.0)**

Replace in the Tech Stack section:

```
- **Retrofit 3.0.0** + Gson for networking with custom certificate pinning
```

with:

```
- **Retrofit 2.9.0** + Gson for networking with custom certificate pinning
```

- [ ] **Step 2: Expand the API endpoints section**

Replace:

```markdown
**Key API endpoints** (v3):
- `POST api/v3/invoices` — submit invoices
- `GET api/v3/status` — fetch taxes/status
- `GET api/v3/environment-parameters` — configuration
```

with:

```markdown
**API Integration** — two paths, both using v3 endpoints:

VSDC (`ApiService`) — requires client certificate + PAC header:
- `POST api/v3/invoices` — submit invoices
- `GET api/v3/status` — fetch taxes/status
- `GET api/v3/environment-parameters` — environment configuration

ESDC (`ApiServiceESDC`) — no certificate, no PAC header:
- `POST api/v3/invoices` — submit invoices
- `POST api/v3/pin` — verify PIN
- `GET api/v3/status` — fetch status
- `GET api/v3/environment-parameters` — environment configuration
- `GET api/v3/attention` — check for alerts

File Service (`ApiFileService`):
- `GET {url}` — download certificates/files from dynamic URL

Full API reference: `docs/api-reference.md`
```

- [ ] **Step 3: Add Data Models section after the Data layer section**

Add after the `PrefService` line:

```markdown
**Key data models**:
- `data/models/` — API response DTOs (`InvoiceResponse`, `StatusResponse`, `EnvResponse`, `ErrorResponse`, `CertData`, `EnvData`)
- `data/params/` — API request objects (`InvoiceRequest`, `PaymentItem`)
- `data/models/Item.kt` — line item for invoice submission
- `data/models/TaxItem.kt` — tax label with rate and display value
```

- [ ] **Step 4: Commit**

```bash
git add CLAUDE.md
git commit -m "Update CLAUDE.md with accurate Retrofit version, all API endpoints, and data model references"
```

---

### Task 3: Update `README.md`

**Files:**
- Modify: `README.md`

- [ ] **Step 1: Rewrite README.md with complete developer documentation**

Replace the entire file with:

```markdown
# TaxCore Mobile POS

An Android point-of-sale application for small and medium-sized businesses. Handles invoice creation, catalog management, journal tracking, and tax compliance via the TaxCore API.

## Disclaimer

> TaxCore mobile POS is a free app, available for commercial use, therefore we are not responsible for
> the contents of the imported/exported files, and we are not responsible for any lost data, corrupted
> or damaged imported/exported files, so always make a backup.
> We do not take responsibility for decisions taken and data entered by the users of TaxCore mobile
> POS, based solely on the information provided in this app.

## Technology Stack

| Component | Version / Detail |
|-----------|-----------------|
| Language | Kotlin 2.1.0 |
| JDK | 17 |
| Min SDK | Android 7.0 (API 24) |
| Target SDK | Android 36 |
| Build | Gradle 8.13, single module (`:app`), Groovy-based `app/build.gradle` |
| UI | View Binding (XML layouts, no Compose) |
| Database | Realm 10.19.0 (schema v3) |
| Networking | Retrofit 2.9.0 + Gson, custom certificate pinning |
| DI | Dagger 2.21 (KAPT) |
| Crash Reporting | Firebase Crashlytics |
| Events | EventBus |
| Preferences | EncryptedSharedPreferences |

## Prerequisites

- Android Studio (latest stable)
- JDK 17
- Android SDK 36
- Debug keystore at `keys/taxcore-debug.jks` (credentials in `gradle.properties`)

## Building the Project

```bash
# Clone the repository
git clone https://github.com/Data-Tech-International/Taxcore-MobilePOS-Android.git

# Build debug variant
./gradlew assembleDebug

# Run unit tests
./gradlew test

# Clean build
./gradlew clean

# Print version information
./gradlew printVersionInformation
```

## Architecture

**MVP-lite pattern** with Dagger 2 dependency injection:

- Activities extend `BaseActivity` (implements `HasSupportFragmentInjector`)
- Fragments contain presentation logic directly (no separate Presenter classes)
- DI graph: `AppComponent` -> `AppModule` + `ActivityBuilder` -> `MainActivityModule` (binds fragments)

**Navigation flow:**

`SplashActivity` -> `DashboardActivity` -> feature screens (Invoice, Catalog, Journal, Settings)

**Data layer:**

| Package | Purpose |
|---------|---------|
| `data/realm/` | Realm model classes (Item, Journal, Cashier, Taxes, Cert) |
| `data/local/` | Manager classes for database operations |
| `data/api/` | Retrofit API services and client with certificate handling |
| `data/models/` | API response DTOs |
| `data/params/` | API request objects |

## API Integration

The app integrates with the TaxCore v3 API via two paths:

- **VSDC** — certificate-authenticated, requires PAC header (uses `ApiService`)
- **ESDC** — unauthenticated alternative (uses `ApiServiceESDC`)

See [docs/api-reference.md](docs/api-reference.md) for the full endpoint and data model reference.

## Localization

Supported languages: French (fr), Serbian (sr), Bosnian (bs). Dynamic locale switching via `CtxUtils.updateLocale()` with context wrapper.

## Versioning

Version scheme: `versionMajor * 10000 + versionMinor * 100 + versionPatch * 10 + appVersionBuild`

Defined in `app/build.gradle`. Current version: **3.5.1**.

## CI/CD

GitHub Actions (`.github/workflows/v3-release.yml`) builds on pushes to `main-v3` / `purs` branches and PRs. Debug APKs are uploaded to Firebase App Distribution.

## Contributing

1. Fork this repository
2. Create an issue
3. Create a branch
4. Make your changes and commit
5. Push to GitHub
6. Submit a PR for review

**Commit messages:** Use present tense describing what the commit does to the code (e.g., "Add search filter to catalog" not "Added search filter").

## License

TaxCore mobile POS is [MIT licensed](./LICENSE).
```

- [ ] **Step 2: Commit**

```bash
git add README.md
git commit -m "Rewrite README with complete developer documentation, architecture, and API reference link"
```

---

### Task 4: Update `CHANGELOG.md`

**Files:**
- Modify: `CHANGELOG.md`

- [ ] **Step 1: Add missing entries under 3.5.1**

The git log shows two changes not in the current CHANGELOG under 3.5.1:

- `e72c84a Refactor PrefService to use edit{} syntax and add Crashlytics`
- `92a2a02 Optimize journal import by loading only invoice numbers`

Add these to the `[3.5.1]` section. Insert after the existing "Added" items and before the "Fixed" section:

```markdown
### Changed

- Refactored PrefService to use `edit{}` syntax
- Added Firebase Crashlytics integration for crash reporting
- Optimized journal import by loading only invoice numbers instead of full objects
```

- [ ] **Step 2: Commit**

```bash
git add CHANGELOG.md
git commit -m "Add missing PrefService refactor, Crashlytics, and journal import optimization to CHANGELOG 3.5.1"
```

---

### Task 5: Add KDoc to API layer (ApiService, ApiServiceESDC, ApiFileService, APIClient)

**Files:**
- Modify: `app/src/main/java/online/taxcore/pos/data/api/ApiService.kt`
- Modify: `app/src/main/java/online/taxcore/pos/data/api/ApiServiceESDC.kt`
- Modify: `app/src/main/java/online/taxcore/pos/data/api/ApiFileService.kt`
- Modify: `app/src/main/java/online/taxcore/pos/data/api/APIClient.kt`

- [ ] **Step 1: Add KDoc to ApiService.kt**

Add interface-level KDoc before `interface ApiService {`:

```kotlin
/**
 * VSDC (Vendor Secure Digital Controller) API service.
 *
 * All endpoints require client certificate authentication and a PAC header.
 * Use [APIClient.vsdc] to create an instance.
 */
interface ApiService {
```

Add method-level KDoc before each method. Before `fun createInvoice`:

```kotlin
    /** Submit an invoice to the tax authority. */
```

Before `fun getTaxes`:

```kotlin
    /** Fetch current tax rates and system status. */
```

Before `fun fetchEnvParams`:

```kotlin
    /** Fetch environment configuration (organization, endpoints, timezone). */
```

- [ ] **Step 2: Add KDoc to ApiServiceESDC.kt**

Add interface-level KDoc before `interface ApiServiceESDC {`:

```kotlin
/**
 * ESDC (Electronic Secure Digital Controller) API service.
 *
 * Alternative integration path — no client certificate or PAC header required.
 * Use [APIClient.esdc] to create an instance.
 */
interface ApiServiceESDC {
```

Before `fun createInvoice`:

```kotlin
    /** Submit an invoice via ESDC. */
```

Before `fun verifyPin`:

```kotlin
    /** Verify a PIN code against the ESDC. */
```

Before `fun fetchStatus`:

```kotlin
    /** Fetch current tax rates and system status. */
```

Before `fun fetchEnvParams`:

```kotlin
    /** Fetch environment configuration. */
```

Before `fun attention`:

```kotlin
    /** Check for attention/alert messages from the ESDC. */
```

- [ ] **Step 3: Add KDoc to ApiFileService.kt**

Add interface-level KDoc before `interface ApiFileService {`:

```kotlin
/**
 * File download service for fetching certificates and configuration files
 * from dynamic URLs. Use [APIClient.core] to create an instance.
 */
interface ApiFileService {
```

Before `fun download`:

```kotlin
    /** Download a file from the given fully-qualified [fileUrl]. */
```

- [ ] **Step 4: Add KDoc to APIClient.kt**

Add class-level KDoc before `class APIClient {`:

```kotlin
/**
 * Factory for creating Retrofit API service instances.
 *
 * Three integration paths:
 * - [vsdc] — certificate-authenticated VSDC service
 * - [esdc] — unauthenticated ESDC service
 * - [core] — file download service
 */
class APIClient {
```

Before `fun vsdc`:

```kotlin
        /**
         * Create an [ApiService] for VSDC communication.
         * Requires [clientAuthority] for TLS mutual authentication.
         * Base URL is extracted from the client certificate.
         */
```

Before `fun esdc`:

```kotlin
        /**
         * Create an [ApiServiceESDC] for ESDC communication.
         * @param url Base URL of the ESDC endpoint.
         */
```

Before `fun core`:

```kotlin
        /**
         * Create an [ApiFileService] for downloading files.
         * @param baseUrl Base URL of the TaxCore API. Trailing slash is added if missing.
         */
```

- [ ] **Step 5: Build to verify KDoc syntax**

Run: `./gradlew assembleDebug`
Expected: BUILD SUCCESSFUL, no new warnings from KDoc

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/online/taxcore/pos/data/api/ApiService.kt \
       app/src/main/java/online/taxcore/pos/data/api/ApiServiceESDC.kt \
       app/src/main/java/online/taxcore/pos/data/api/ApiFileService.kt \
       app/src/main/java/online/taxcore/pos/data/api/APIClient.kt
git commit -m "Add KDoc to API service interfaces and client factory"
```

---

### Task 6: Add KDoc to response models (InvoiceResponse, StatusResponse, EnvResponse, ErrorResponse)

**Files:**
- Modify: `app/src/main/java/online/taxcore/pos/data/models/InvoiceResponse.kt`
- Modify: `app/src/main/java/online/taxcore/pos/data/models/StatusResponse.kt`
- Modify: `app/src/main/java/online/taxcore/pos/data/models/EnvResponse.kt`
- Modify: `app/src/main/java/online/taxcore/pos/data/models/ErrorResponse.kt`

- [ ] **Step 1: Add KDoc to InvoiceResponse.kt**

Before `class InvoiceResponse {`:

```kotlin
/** Response from `POST /api/v3/invoices` — contains the fiscal verification data for a submitted invoice. */
class InvoiceResponse {
```

- [ ] **Step 2: Add KDoc to StatusResponse.kt and related classes**

Before `class StatusResponse {`:

```kotlin
/** Response from `GET /api/v3/status` — contains tax rates, supported languages, and general status codes. */
class StatusResponse {
```

Before `fun getTaxLabels`:

```kotlin
    /**
     * Extract tax labels from [currentTaxRates], formatting the display value
     * as `%` for percentage categories or the country's currency symbol for amount-per-quantity categories.
     */
```

Before `fun hasErrors`:

```kotlin
    /** Returns `true` if any general status code (GSC) starts with "2", indicating an error. */
```

Before `class CurrentTaxRate`:

```kotlin
/** A tax rate group with a validity date and associated categories. */
```

Before `class TaxCategory2`:

```kotlin
/** A tax category containing one or more tax rates. [categoryType] `"2"` = amount per quantity, otherwise percentage. */
```

Before `class TaxRate2`:

```kotlin
/** A single tax rate within a category, identified by its [label] code. */
```

- [ ] **Step 3: Add KDoc to EnvResponse.kt**

Before `data class EnvResponse`:

```kotlin
/** Response from `GET /api/v3/environment-parameters` — environment configuration from the tax authority. */
```

Before `data class Endpoints`:

```kotlin
/** Service endpoint URLs returned as part of the environment configuration. */
```

- [ ] **Step 4: Add KDoc to ErrorResponse.kt**

Before `class ErrorResponse {`:

```kotlin
/** Error response body returned by v3 API endpoints on failure. JSON keys are PascalCase (`Message`, `MessageDetails`). */
```

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/online/taxcore/pos/data/models/InvoiceResponse.kt \
       app/src/main/java/online/taxcore/pos/data/models/StatusResponse.kt \
       app/src/main/java/online/taxcore/pos/data/models/EnvResponse.kt \
       app/src/main/java/online/taxcore/pos/data/models/ErrorResponse.kt
git commit -m "Add KDoc to API response models"
```

---

### Task 7: Add KDoc to remaining models (CertData, EnvData, Item, InvoiceItem, TaxItem) and request models

**Files:**
- Modify: `app/src/main/java/online/taxcore/pos/data/models/CertData.kt`
- Modify: `app/src/main/java/online/taxcore/pos/data/models/EnvData.kt`
- Modify: `app/src/main/java/online/taxcore/pos/data/models/Item.kt`
- Modify: `app/src/main/java/online/taxcore/pos/data/models/InvoiceItem.kt`
- Modify: `app/src/main/java/online/taxcore/pos/data/models/TaxItem.kt`
- Modify: `app/src/main/java/online/taxcore/pos/data/params/InvoiceRequest.kt`

- [ ] **Step 1: Add KDoc to CertData.kt**

Before `data class CertData(`:

```kotlin
/**
 * Data extracted from an X.509 client certificate.
 * Computed properties ([commonName], [serialNumber], etc.) are parsed from the [subject] DN string.
 * Use [extract] to create an instance from an [X509Certificate].
 */
```

Before `companion object {`:

```kotlin
    companion object {
        /** Extract certificate data from an [X509Certificate]. */
```

- [ ] **Step 2: Add KDoc to EnvData.kt**

Before `data class EnvData(`:

```kotlin
/** Configuration data for a TaxCore environment, including both VSDC and ESDC endpoints. */
```

- [ ] **Step 3: Add KDoc to Item.kt**

Before `class Item {`:

```kotlin
/** A line item included in an invoice request. Represents a product or service with quantity, price, and tax labels. */
```

- [ ] **Step 4: Add KDoc to InvoiceItem.kt**

Before `class InvoiceItem {`:

```kotlin
/** A line item returned in an [InvoiceResponse][online.taxcore.pos.data.models.InvoiceResponse]. */
```

- [ ] **Step 5: Add KDoc to TaxItem.kt**

Before `data class TaxItem(`:

```kotlin
/** A tax label with its rate, used for both display and invoice submission. [value] is `%` or a currency symbol. */
```

- [ ] **Step 6: Add KDoc to InvoiceRequest.kt**

Before `class InvoiceRequest {`:

```kotlin
/** Request body for `POST /api/v3/invoices`. Contains invoice metadata, payment info, and line items. */
```

Before `class PaymentItem(`:

```kotlin
/** A single payment entry within a split-payment invoice. */
```

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/online/taxcore/pos/data/models/CertData.kt \
       app/src/main/java/online/taxcore/pos/data/models/EnvData.kt \
       app/src/main/java/online/taxcore/pos/data/models/Item.kt \
       app/src/main/java/online/taxcore/pos/data/models/InvoiceItem.kt \
       app/src/main/java/online/taxcore/pos/data/models/TaxItem.kt \
       app/src/main/java/online/taxcore/pos/data/params/InvoiceRequest.kt
git commit -m "Add KDoc to data models and request classes"
```

---

### Task 8: Add KDoc to manager classes (CatalogManager, InvoiceManager, JournalManager, TaxesManager, CertManager)

**Files:**
- Modify: `app/src/main/java/online/taxcore/pos/data/local/CatalogManager.kt`
- Modify: `app/src/main/java/online/taxcore/pos/data/local/InvoiceManager.kt`
- Modify: `app/src/main/java/online/taxcore/pos/data/local/JournalManager.kt`
- Modify: `app/src/main/java/online/taxcore/pos/data/local/TaxesManager.kt`
- Modify: `app/src/main/java/online/taxcore/pos/data/local/CertManager.kt`

- [ ] **Step 1: Add KDoc to CatalogManager.kt**

Before `object CatalogManager {`:

```kotlin
/** Manages catalog items in Realm — CRUD operations, filtering, and favorites. */
```

Before `fun hasCatalogItems`:

```kotlin
    /** Returns `true` if the catalog contains at least one item. */
```

Before `fun loadCatalogItems`:

```kotlin
    /** Load all catalog items from Realm. */
```

Before `fun replaceCatalog`:

```kotlin
    /** Replace the entire catalog and associated taxes with [catalogList]. Deletes all existing items first. */
```

Before `fun loadFilteredItems`:

```kotlin
    /** Load catalog items matching the current filter criteria ([itemName], [unitPrice], [gtinNum], [appliedTaxes]). */
```

Before `fun toggleFavoriteItem`:

```kotlin
    /** Toggle the favorite status of [item] in Realm and invoke [onSuccess] within the transaction. */
```

Before `fun getFilterItemsByNameAndBarcode`:

```kotlin
    /** Filter items by [pattern] — matches barcode if numeric, otherwise matches name (case-insensitive). */
```

Before `fun resetFilter`:

```kotlin
    /** Reset all filter criteria to defaults. */
```

- [ ] **Step 2: Add KDoc to InvoiceManager.kt**

Before `object InvoiceManager {`:

```kotlin
/** Holds the in-memory list of items selected for the current invoice being created. */
```

- [ ] **Step 3: Add KDoc to JournalManager.kt**

Before `object JournalManager {`:

```kotlin
/** Manages journal (invoice history) entries in Realm — querying, filtering, saving, and export support. */
```

Before `fun hasJournalItems`:

```kotlin
    /** Returns `true` if the journal contains at least one entry. */
```

(Note: `getExistingInvoiceNumbers`, `queryJournalItems`, `queryFilteredItems`, and `loadJournalItems` already have KDoc — skip these.)

Before `fun saveItem`:

```kotlin
    /** Save a completed invoice as a journal entry, serializing [items] to JSON. */
```

Before `fun resetFilter`:

```kotlin
    /** Reset all journal filter criteria to defaults. */
```

- [ ] **Step 4: Add KDoc to TaxesManager.kt**

Before `object TaxesManager {`:

```kotlin
/** Manages active tax settings in Realm — storing, retrieving, and clearing tax rate configurations. */
```

Before `fun replaceActiveTaxItems`:

```kotlin
    /** Replace all stored tax settings with [taxItems]. Deletes existing entries first. */
```

Before `fun getAllTaxes`:

```kotlin
    /** Load all tax settings as detached Realm copies. */
```

Before `fun removeAllTaxes`:

```kotlin
    /** Delete all tax settings from Realm. */
```

- [ ] **Step 5: Add KDoc to CertManager.kt**

Before `object CertManager {`:

```kotlin
/** Manages client certificates in Realm — save, load, list, and remove PFX certificate data. */
```

Before `fun saveCert`:

```kotlin
    /** Save or update a certificate. If a cert with the same [name] exists, it is updated in place. */
```

Before `fun loadCert`:

```kotlin
    /** Load a single certificate by [name] (case-insensitive), or `null` if not found. */
```

Before `fun loadCerts`:

```kotlin
    /** Load all stored certificates. */
```

Before `fun removeCert`:

```kotlin
    /** Remove the certificate matching [name] (case-insensitive). */
```

- [ ] **Step 6: Build to verify all KDoc**

Run: `./gradlew assembleDebug`
Expected: BUILD SUCCESSFUL

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/online/taxcore/pos/data/local/CatalogManager.kt \
       app/src/main/java/online/taxcore/pos/data/local/InvoiceManager.kt \
       app/src/main/java/online/taxcore/pos/data/local/JournalManager.kt \
       app/src/main/java/online/taxcore/pos/data/local/TaxesManager.kt \
       app/src/main/java/online/taxcore/pos/data/local/CertManager.kt
git commit -m "Add KDoc to local manager classes"
```

---

### Task 9: Final verification

- [ ] **Step 1: Run full build**

Run: `./gradlew clean assembleDebug`
Expected: BUILD SUCCESSFUL

- [ ] **Step 2: Run tests**

Run: `./gradlew test`
Expected: All tests pass, identical to pre-change results

- [ ] **Step 3: Verify all documentation links**

Check that `README.md` link to `docs/api-reference.md` resolves:
Run: `ls docs/api-reference.md`
Expected: File exists

Check that `CLAUDE.md` reference to `docs/api-reference.md` is present:
Run: `grep "api-reference.md" CLAUDE.md`
Expected: Match found

- [ ] **Step 4: Verify endpoint accuracy — cross-check docs against code**

Run: `grep -n "api/v3/" app/src/main/java/online/taxcore/pos/data/api/ApiService.kt app/src/main/java/online/taxcore/pos/data/api/ApiServiceESDC.kt`

Compare the output against `docs/api-reference.md` — every endpoint in code must appear in the reference doc with the correct HTTP method.

- [ ] **Step 5: Update spec status**

In `docs/specs/documentation-and-endpoints-update-spec.md`, mark:

```markdown
- [x] Specification approved
- [x] Implementation planned
- [x] Implementation started
- [x] Testing complete
```
