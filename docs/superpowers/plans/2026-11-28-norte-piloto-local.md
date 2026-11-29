# Norte Local Pilot Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build and verify an independent Android pilot of Norte for offers within São Paulo capital.

**Architecture:** The Android app captures and reads the shared offer, then publishes the destination history and updates the same notice with the estimated route. A loopback Spring Boot service handles address lookup and pavement analysis. A separate simulator supplies repeatable OCR cases.

**Tech Stack:** Android Java, Gradle 8.9, Android Gradle Plugin 8.7.3, ML Kit 16.0.1, Java 21, Spring Boot 3.5.7, Maven, ADB.

**Spec:** [Norte pilot design](../specs/2026-11-28-norte-piloto-local-design.md)

## Global Constraints

- Target only the municipality of São Paulo. Query Photon for each distinct offer, with address-result caching bypassed in both app and API. A confirmed destination can still show the 1 km history with an out-of-city pickup. Route notices require two confirmed endpoints in the city. Routes crossing the city boundary show partial coverage in the details.
- Keep OCR and SSP counts on the phone. Discard captures. Exclude raw captures, addresses from real offers, tokens and passenger data from logs, test evidence and commits.
- Target 7 seconds from offer visibility to the first useful destination notice. Update that same notice with the route. Establish the status explicitly for an ambiguous address, unavailable service or missing coverage. An unavailable status does not satisfy the latency target.
- Commit locally in a fresh, independent repository at `../Norte` on `feat/piloto-local`. Copy from the current SafeRide working tree, including its uncommitted improvements. Preserve those files, the index and Git history in SafeRide. Publication is a separate decision.
- Use concise Conventional Commits in English, without emoji. Keep generated APKs, JARs, keystores and local settings outside Git.

## Review Focus

- An identical address on a later offer still calls Photon. Task 1 checks repeated fresh requests against a counted test upstream.
- An out-of-city segment yields partial coverage when the route also has evaluated in-city sections. Task 1 retains the RoutePavement regression test.
- OCR can lose the dash or render it as a period between number and district. Task 2 retains the parser regression and checks the actual simulator images.
- A withdrawn or replaced offer never receives an old lookup result. Task 2 keeps the OfferSession and notification tests.
- With a confirmed destination and a pickup outside the city, show SSP history and an unavailable route. Task 2 verifies this at the reader boundary. If the server cannot confirm even the destination, show explicit unavailable states. Task 3 verifies that on a captured offer.

---

### Task 1. Extract the pilot API and versioned data

**Files:** `.gitignore`, the two Norte documents under `docs/superpowers/`, `api/pom.xml`, `api/src/main/java/br/com/norte/api/NorteApplication.java`, `api/src/main/java/br/com/norte/api/{PlaceController,PlaceResults,TravelController,CityBoundary,RoutePavement}.java`, `api/src/main/resources/{application.properties,data/}`, `api/src/test/java/br/com/norte/api/{PlaceControllerTest,PlaceResultsTest,RoutePavementTest}.java`.

**Interfaces:** `GET /api/v1/places?fresh=true&q=...` returns an array with `id`, `name`, `address`, `latitude`, `longitude`, `accuracy`, `city`, `street` and `district`. `POST /api/v1/route/pavement` accepts JSON numbers `fromLat`, `fromLon`, `toLat` and `toLon`. It returns `coverage` (`full`, `partial` or `unavailable`), `sourceDate` (ISO date or null) and `streets` (array of strings in route order). Keep the existing `places.url` override for test upstreams.

- [ ] Set up the small Maven module with Spring Web, Validation and Test. Add ignores for `target/`, `build/`, `.gradle/`, `local.properties`, APKs, release keys and secrets. Keep the checked-in Gradle wrapper JAR. Copy the approved spec, this plan and the existing `PlaceControllerTest`, `PlaceResultsTest` and `RoutePavementTest` into Norte. Keep the assertions from `repeatedFreshSearchesReachPhotonEvenWithARecentCachedResult` and `distinguishesCrossingUnnamedMissingAndOutside`.
- [ ] Run `mvn -f api/pom.xml test`. At this point the copied tests should fail to compile because the Norte implementations are missing.
- [ ] Copy the working search, route and boundary code from `saferide/services/api`. Keep the two pilot endpoints. In `RoutePavement(ObjectMapper json)`, load `sp156-pavement.json` and `sao-paulo-limite.geojson` from classpath resources at startup. Include `ssp-vehicles.json` for the Android build. Bind to `127.0.0.1:8080` by default and permit overriding the port for the launcher.
- [ ] Run `mvn -f api/pom.xml package`. Expect passing tests and the executable `api/target/norte-api-0.1.0.jar`. Commit as `feat(api): extract the local pilot endpoints`.

### Task 2. Package the Norte reader and simulator

**Files:** `android/{settings.gradle,build.gradle,gradle.properties,prepare_context.py,gradlew,gradlew.bat,gradle/wrapper/}`, `android/src/{main,debug,test,androidTest}/`, `android/simulador/`, `android/fixtures/`.

**Interfaces:** App IDs and namespaces `br.com.norte.android` and `br.com.norte.simulador`. Preserve the network contracts from Task 1 and the debug base URL `http://localhost:8080`. Read the SSP and IBGE sources from `../api/src/main/resources/data`, relative to the Android Gradle root. The simulator stays independently installable.

- [ ] Set up the Android build and copy the reader tests and synthetic print instrumentation from the current working tree. Keep `readsCompleteSimulatorAddressesWithoutADestinationLabel`, `repeatedFramesKeepDeadlineAndRejectOldCallbacks` and the checks of the actual Paulista and Ibirapuera images at 432 and 810 px. Run `gradlew.bat :testDebugUnitTest` before copying the implementation. Expect compilation failures for the missing app classes.
- [ ] Copy the Android sources and simulator from `saferide/experiments/ocr-android`. Set the app label to **Norte** and the start button to **Iniciar leitura**. Keep the permission flow, two-line panel, **Detalhes**, **Parar** and the status **Percurso indisponível**. Remove the manual WhatsApp test, financial settings and their exclusive code and tests. Preserve the parser's use of the fare to distinguish offers. Keep the generated São Paulo fixtures and their test runner.
- [ ] Extend `CapitalOfferCheck.run(Context, Bundle)` with an out-of-city pickup such as `Av. Guarulhos, 3810, Guarulhos - SP` and the confirmed Paulista destination. Assert that the destination callback has a point and the route summary is **Percurso indisponível**. Keep its existing ambiguous-candidate fixture test.
- [ ] From `android/`, run `gradlew.bat :testDebugUnitTest :assembleDebug :assembleDebugAndroidTest :simulador:assembleDebug`. Expect a successful build and the correct app IDs. Verify the driver APK excludes the simulator image assets. Install the driver and test APKs on the Android test device and run `adb shell am instrument -w -e mode prints br.com.norte.android.test/br.com.norte.android.PublicCardCheck`. Expect both endpoints recognized for each print at both sizes and `INSTRUMENTATION_CODE: -1`. Commit as `feat(android): package the Norte reader and simulator`.

### Task 3. Run and document the local pilot

**Files:** `README.md`, `scripts/Testar-Norte.ps1`, `docs/dados.md`, `docs/piloto-local.md`.

**Interfaces:** `scripts/Testar-Norte.ps1 -Serial <adb-id>` loads the artifacts from Tasks 1 and 2, starts the backend on a loopback port selected by the launcher, forwards handset port `8080`, installs the APKs and opens the simulator. On exit close the owned server and restore any previous forwarding superseded by the launcher.

- [ ] Adapt the existing PowerShell launcher. Confirm all three artifact paths exist before starting the server or issuing any ADB mutation. Document build requirements, ADB setup, capture consent and attribution. Record SSP January–September 2026, SP156 July–September 2026 as published on 13 October 2026, and IBGE municipality code 3550308.
- [ ] Parse the launcher with the PowerShell parser API. Expect zero syntax errors. With an artifact absent, verify the script names the missing file and exits before changing the phone or starting a server.
- [ ] Share the simulator screen with the Norte reader and test Paulista and Ibirapuera to exercise capture, OCR, server and overlay together. Switch offers before a previous response completes and confirm the old notice stays withdrawn. Run instrumentation mode `capital` with the backend connected to verify the out-of-city pickup and ambiguous result checks from Task 2. Disconnect the server, confirm explicit unavailable statuses, reconnect and confirm recovery with a new offer.
- [ ] Record elapsed time from offer visibility to the first useful notice. Report the destination and route times separately for handset and emulator. Keep any missed target visible in the record.
- [ ] If the handset and the driver’s consent are available, verify an actual Uber Driver offer while parked. Record elapsed time, accepted or unconfirmed addresses, and whether the original accept control remains accessible. If waiting for a real offer or human capture consent, record that acceptance item as pending.
- [ ] Inspect the staged files for private data and generated binaries. Commit the launcher and its instructions as `feat(pilot): add the local launcher`. Commit any separately recorded verification evidence as `docs(pilot): record local verification results`.
