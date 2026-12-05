# Feature: Documentation & Endpoint Reference Update

## Overview

The project's documentation (README.md, CLAUDE.md, CHANGELOG.md, and inline code comments) has fallen out of sync with the actual v3 codebase. This effort brings all documentation artifacts up to date — accurate API endpoint references, current architecture descriptions, correct build/setup instructions, and KDoc on public API surfaces — so that new and existing developers can rely on the docs as a single source of truth.

## User Stories

- As a **new developer**, I want accurate setup and build instructions in the README so that I can get the project running without tribal knowledge.
- As a **developer working on networking**, I want a complete API reference (endpoints, headers, request/response shapes) so that I don't have to reverse-engineer Retrofit interfaces.
- As a **developer reading code**, I want KDoc on public classes, interfaces, and manager methods so that I understand intent without tracing every call path.
- As a **Claude Code user**, I want CLAUDE.md to reflect the true current state of the project so that AI-assisted development produces accurate suggestions.

## Requirements

### Functional Requirements

1. **FR-1**: Update `README.md` with accurate project description, setup prerequisites (JDK 17, Android SDK 36, debug keystore), build commands, architecture overview, and contribution guidelines.
2. **FR-2**: Update `CLAUDE.md` to reflect all current API endpoints (both VSDC and ESDC services), data models, and any architectural details that have drifted.
3. **FR-3**: Update `CHANGELOG.md` to include all releases through 3.5.1 with accurate descriptions.
4. **FR-4**: Create `docs/api-reference.md` — a dedicated, comprehensive API reference documenting all three Retrofit service interfaces (`ApiService`, `ApiServiceESDC`, `ApiFileService`), their endpoints, headers, authentication requirements, and request/response models.
5. **FR-5**: Add KDoc comments to public API surfaces: Retrofit service interfaces, all data models (`data/models/`, `data/params/`), manager classes (`data/local/`), and the `APIClient` factory methods.
6. **FR-6**: Ensure all endpoint paths, HTTP methods, and header requirements documented match the actual Retrofit interface definitions in code.

### Non-Functional Requirements

1. **NFR-1**: Documentation must be written in English, using clear and concise language suitable for an internal development team.
2. **NFR-2**: No runtime behavior changes — this is a docs-only update. The app must build and pass tests identically before and after.
3. **NFR-3**: KDoc additions must not trigger any new lint warnings or compilation issues.

## UI/UX

Not applicable — no UI changes.

## Technical Design

### Files to Update

#### 1. `README.md` (root)

Current state: Minimal, partially outdated.

Updated structure:
- **Project Overview** — what TaxCore Mobile POS is, target users (small/medium businesses)
- **Tech Stack** — Kotlin 2.1.0, SDK versions, key libraries with versions
- **Prerequisites** — JDK 17, Android Studio, debug keystore setup
- **Build & Run** — all Gradle commands (assembleDebug, test, clean, printVersionInformation)
- **Architecture** — MVP-lite pattern, Dagger 2 DI graph, navigation flow, data layer breakdown
- **API Integration** — summary of VSDC vs ESDC paths, link to `docs/api-reference.md`
- **Localization** — supported languages (fr, sr, bs), how locale switching works
- **CI/CD** — GitHub Actions workflow, Firebase App Distribution
- **Versioning** — scheme explanation, current version
- **Contributing** — branch naming, commit message conventions, PR process
- **License** — MIT

#### 2. `CLAUDE.md` (root)

Update the following sections to match current code:
- **API Endpoints**: Add ESDC-specific endpoints (`POST api/v3/pin`, `GET api/v3/attention`) and `ApiFileService` dynamic URL download
- **Architecture**: Clarify the two API integration paths (VSDC with certificate auth vs ESDC without)
- **Data Models**: Add mention of key response/request models and their locations
- **Custom Commands**: Verify all listed commands still exist

#### 3. `CHANGELOG.md` (root)

- Verify all entries through 3.5.1 are present and accurate
- Ensure recent changes (journal import optimization, PrefService refactor, Crashlytics addition, search filter, drag handle) are documented under 3.5.1

#### 4. `docs/api-reference.md` (new file)

Structure:
```
# TaxCore Mobile POS — API Reference

## Authentication
- VSDC: PAC header (`RequestInterceptor`), client certificate (TrustAuthority)
- ESDC: No PAC header required

## VSDC API (ApiService)
### POST /api/v3/invoices
- Headers: Content-Type: application/json, PAC
- Request body: InvoiceRequest
- Response: InvoiceResponse
- Error response: ErrorResponse

### GET /api/v3/status
- Headers: Content-Type: application/json, PAC
- Response: StatusResponse

### GET /api/v3/environment-parameters
- Headers: Content-Type: application/json, PAC
- Response: EnvResponse

## ESDC API (ApiServiceESDC)
### POST /api/v3/invoices
- Request body: InvoiceRequest
- Response: InvoiceResponse

### POST /api/v3/pin
- Request body: TBD (verify from code)
- Response: TBD

### GET /api/v3/status
- Response: StatusResponse

### GET /api/v3/environment-parameters
- Response: EnvResponse

### GET /api/v3/attention
- Response: TBD (verify from code)

## File Service (ApiFileService)
### GET {dynamic URL}
- Downloads certificates/files from TaxCore API

## Data Models
### Request Models
- InvoiceRequest — full field listing with types
- PaymentItem — amount, paymentType

### Response Models
- InvoiceResponse — full field listing
- StatusResponse — includes tax rate extraction logic
- EnvResponse — environment configuration
- ErrorResponse — error message structure
- CertData, EnvData — certificate and environment metadata
```

#### 5. Inline KDoc (code files)

Target files and scope:

| File | What to document |
|------|-----------------|
| `data/api/ApiService.kt` | Interface KDoc, each endpoint method |
| `data/api/ApiServiceESDC.kt` | Interface KDoc, each endpoint method |
| `data/api/ApiFileService.kt` | Interface KDoc, download method |
| `data/api/APIClient.kt` | Class KDoc, each factory method (vsdc, esdc, core) |
| `data/models/InvoiceResponse.kt` | Class and field KDoc |
| `data/models/StatusResponse.kt` | Class, fields, and helper methods |
| `data/models/EnvResponse.kt` | Class and nested Endpoints |
| `data/models/ErrorResponse.kt` | Class KDoc |
| `data/models/CertData.kt` | Class and computed properties |
| `data/models/EnvData.kt` | Class KDoc |
| `data/models/Item.kt` | Class KDoc |
| `data/models/InvoiceItem.kt` | Class KDoc |
| `data/models/TaxItem.kt` | Class KDoc |
| `data/params/InvoiceRequest.kt` | Class and field KDoc |
| `data/local/CatalogManager.kt` | Public methods |
| `data/local/InvoiceManager.kt` | Public methods |
| `data/local/JournalManager.kt` | Public methods |
| `data/local/TaxesManager.kt` | Public methods |
| `data/local/CertManager.kt` | Public methods |

### API Changes

None — endpoints are not changing. This is documentation-only.

### Dependency Injection

No changes.

### Navigation

No changes.

### State Management

No changes.

## Acceptance Criteria

- [ ] `README.md` contains accurate prerequisites, build commands, architecture overview, and all sections listed in FR-1
- [ ] `CLAUDE.md` lists all endpoints from all three Retrofit service interfaces (VSDC, ESDC, File)
- [ ] `CHANGELOG.md` is complete through version 3.5.1 with accurate entries
- [ ] `docs/api-reference.md` exists and documents every endpoint, header, and request/response model
- [ ] Every endpoint documented in `docs/api-reference.md` matches the actual Retrofit interface definition (verified by code review)
- [ ] KDoc added to all files listed in the technical design table above
- [ ] `./gradlew assembleDebug` succeeds with no new warnings from KDoc additions
- [ ] `./gradlew test` passes identically before and after changes
- [ ] No runtime behavior changes introduced

## Out of Scope

- Changing any API endpoint paths, methods, or payloads
- Adding new endpoints or deprecating existing ones
- Generating Swagger/OpenAPI specs from code
- Documenting private/internal implementation details in KDoc
- Translating documentation into non-English languages
- Updating CI/CD pipeline configuration

## Implementation Notes

- Start with `docs/api-reference.md` — it requires reading actual code and becomes the source of truth for updating other docs.
- When adding KDoc to models, verify field names and types against the actual Gson `@SerializedName` annotations.
- For ESDC endpoints (`pin`, `attention`), read the actual Retrofit interface to document request/response types accurately — the exploration above marked these as TBD.
- Run `./gradlew assembleDebug` after KDoc additions to catch any syntax issues early.

## Status

- [x] Specification approved
- [ ] Implementation planned
- [ ] Implementation started
- [ ] Testing complete
- [ ] Released
