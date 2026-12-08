# Changelog

All notable changes to this project will be documented in this file.

## [Unreleased]

## [4.0.0] - 2026-12-05

### Added

- TaxCore POS-SDC protocol v4 support with a global "Protocol version" setting (v3 default)
- Invoice category selector (B2C, B2B, B2G, G2C, G2B, G2G) and tax-excluded item amounts for v4 invoices
- Optional v4 invoice fields: date of supply, document function and invoice additional fields (buyer name and address, seller bank account, invoice note, project name, payment due date, credit/debit note explanation)
- Optional item unit of measure and item code, sent as v4 item additional fields
- Lost sign response recovery: each sign request carries a RequestId, and when the response is lost the app asks the SDC whether the invoice was signed before it sends a new one, so a sale is not signed twice
- Flutter rewrite specification in `docs/specs/flutter-rewrite-spec.md`, with the delivery phase status

### Changed

- Enabled parallel Gradle tooling sync in `gradle.properties`

### Fixed

- Signed invoice is saved to the journal and its receipt is shown even when the screen was locked or the app was in the background while signing
- Finish button is disabled while an invoice is being signed, so a double tap no longer sends two requests
- SDC errors now show the reason for each field, in the app language, instead of a generic message
- PAC and PIN are asked again only when the SDC rejects them, not after every error
- A wrong PIN is no longer resent on the next Finish, and PIN errors show the SDC status description
- Network errors while signing show a translated message instead of a raw English one
- Invoices without a QR code no longer show or print a broken image, and print and share still work
- Opening an imported journal entry with an invalid QR code no longer crashes
- Saved V-SDC configuration and tax rates are kept when the SDC can not be reached at startup
- Startup no longer hangs on the splash screen when the tax rate request fails
- Preferences recovery no longer deletes the journal and stored certificates
- Cancelling the server switch dialog no longer resets the configuration
- Configuration errors show the real cause (network, PAC, server error) instead of always asking for a valid PAC
- Re-downloading a certificate now replaces the stored certificate file
- Invalid E-SDC port is rejected before the configuration is saved
- Stuck loading dialogs and crashes on broken certificates, failed downloads, invalid catalog rows, failed printing and failed journal export
- v4 signing is blocked when an item has a tax label that is not in the current tax rates or whose tax type is unknown
- Upgrading from app versions older than 3.5.2 no longer crashes on start
- An invoice without a reference time no longer sends an empty referent document date
- A lost sign response is looked up with the protocol version it was sent with, so changing the protocol version in settings no longer signs the sale a second time
- A recovered invoice shows its SDC time in local time instead of UTC
- When the SDC finds no invoice right after a sign response is lost, the request stays pending and is checked again on the next Finish, so the sale is not signed twice
- A pending sign request is checked only on the SDC it was sent to, and after a switch to another E-SDC or V-SDC certificate the app asks the cashier instead of looking it up
- Signing no longer crashes when the screen was recreated during the request, for example after a dark mode or font size change, and the signed invoice is saved to the journal first
- A protocol version change in settings now applies to an invoice screen that is already open, so the invoice is no longer signed with the old version and its fields

## [3.5.3] - 2026-09-29

### Removed

- Removed unused READ_MEDIA_IMAGES, READ_MEDIA_VIDEO and READ_MEDIA_AUDIO permissions that blocked Google Play uploads under the Photo and Video Permissions policy
- Removed unnecessary storage permission prompts before export and invoice sharing

## [3.5.2] - 2026-09-01

### Fixed

- Fixed crash when printing invoices whose journal header has fewer lines than expected (e.g. proforma receipts)

### Added

- Temporary diagnostic logging of journal format during PDF printing to identify malformed journal payloads

## [3.5.1] - 2025-12-16

### Added

- Added progress dialogs to journal import/export operations
- Secret export and clear journal option (5-second long press on export button)
- Added search filter to item selection bottom sheet
- Added drag handle and clear button to item search dialog

### Fixed

- Fixed recovery for corrupted EncryptedSharedPreferences
- Fixed `OutOfMemoryError` when loading large journal lists by implementing lazy loading
- Fixed `OutOfMemoryError` during journal export by implementing streaming JSON writer

## [3.5.0] - 2025-10-16

### Added

- Support for Android 16+ (API 36)
- View Binding support for all activities and fragments

### Changed

- Enhanced file management utilities for Android scoped storage
- Improved PDF creation utilities
- Updated dependencies to latest versions
- Migrated from Kotlin synthetic extensions to View Binding
- Updated Gradle to version 8.13
- Updated Kotlin to version 2.1.0
- Optimized imports across the project

## [3.4.0] - 2024-07-22

### Added

- Support for Android 14
- New language Serbian (BA) - `Serbian (Latin) (Bosnia and Herzegovina) (sr-Latn-BA)`

### Changed

- Display tax labels from all category types
- Backup disabled in manifest
- FR translations updated
- Update build gradle version
- Java compatibility version

### Fixed

- Certificate error fallback - PKCS12 key store mac invalid
- Unhandled file import/export exceptions 
- Lint warnings for deprecated syntax
- Layout issue for cashiers

## [3.3.0] - 2023-03-03

### Added

- Support for Android 10+

### Changed

- Files import/export to support Android scoped storage
- Input fields validation according to documentation specification
- Share intent to support Android 10+
- Certificate download location to cache folder
- Update security-crypto lib

### Fixed

- Language switching issue on some devices
- Storage issue on Android 10+
- Empty space after invoice in print mode
- Invoice unit price format

## [3.2.0] - 2022-12-29

### Changed

- Android minSdkVersion to 24 (Android 7)
- Gradle build version updated
- Kotlin version updated
