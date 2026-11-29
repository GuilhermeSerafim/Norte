# Norte Android interface implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development. Steps use checkbox tracking.

**Goal:** Deliver the branded permission-aware home and a compact, accessible offer overlay.

**Architecture:** Retain the Java activity and service entry points. Use themed Material Views on the home and native Views sharing its palette in the overlay. The existing presenters supply all offer content.

**Tech Stack:** Android Java, Gradle, Material Components for Android Views 1.12.0, native Instrumentation.

**Spec:** docs/superpowers/specs/2026-11-29-interface-norte-design.md

## Global Constraints

- Android 8 minimum, compile SDK 35, pt-BR, system font, sp, 48 dp touch targets and at least 4.5:1 text contrast.
- Keep the five-minute session, projected-app consent, notification permission/channel repair flow, flags, OCR timing and data disclosure.
- Use existing simulation and data. Record simulator and physical observations separately.

## Review Focus

- Returning from Settings or revoking overlay permission updates the only primary action.
- Notification denial still allows capture, and a canceled picker permits retry.
- The launcher mask preserves the point of the N and TalkBack reads the brand once.
- At 200% font on compact portrait the full overlay fits the upper half while stop and accept remain accessible.
- A changed offer never inherits expanded or stale content; scrolling and asynchronous route updates preserve the current offer.

### Task 1: Brand and permission-aware home

**Files:** android/build.gradle, android/src/main/AndroidManifest.xml, android/src/main/java/br/com/norte/android/TestActivity.java, android/src/main/res/{values,layout,drawable,mipmap-anydpi-v26,mipmap-anydpi-v33}, android/src/androidTest/java/br/com/norte/android/{PublicCardCheck,HomeUiCheck}.java. Add the mark as a reusable Android vector.

**Interfaces:** Keep TestActivity launcher and capture/service intent contract. Provide color resources norte_ink, norte_ivory and norte_amber for the overlay.

- [ ] Add a home-ui instrumentation mode. Assert one primary control, matching current permission, brand announced once, visible disclosure in the scrollable hierarchy and resolvable adaptive launcher. Run against baseline, expect missing UI.
- [ ] Implement the design's home in layout resources, theme and TestActivity. Use a single north-pointed N vector for header and adaptive launcher with monochrome layer on API 33+. Set ivory and dark ink surfaces and a strong primary action. Preserve the first-request notification flow, repair link, insets and warmup/cancel transitions. Use the design's Portuguese labels.
- [ ] From android run gradlew.bat testDebugUnitTest assembleDebug assembleDebugAndroidTest. Expect BUILD SUCCESSFUL. On a disposable emulator exercise home-ui, overlay permission grant/return, denied notifications, cancellation and retry. Check the silhouette in two masks and at 24 dp. Record observed and unavailable checks.
- [ ] Commit the branded home and its checks as one feature.

### Task 2: Compact offer panel

**Files:** android/src/main/java/br/com/norte/android/{CaptureService,OfferPanelLayout}.java, android/src/main/res/values, android/src/androidTest/java/br/com/norte/android/{PublicCardCheck,OverlayUiCheck}.java.

**Interfaces:** Keep service session callbacks and presenter inputs. OfferPanelLayout is a native layout that measures a scrollable body and fixed action area inside a bounded upper-half window. Consume Task 1 palette resources.

- [ ] Add overlay-ui instrumentation mode with compact portrait sizing, normal and 200% font, a long destination and long route details. Assert measured bottom at or above usable midpoint, content scrollable on overflow and visible actions at least 48 dp. Exercise details, recolher, stop callbacks and reset on the next offer. Run first against baseline and record failure.
- [ ] Integrate the measured layout in showCard/renderOffer. Keep 235 dp width limited to usable width. Use existing pictograms, amber for warning and neutral ivory for normal rows, an opaque dark background and distinct destination/route hierarchy. Keep reconfirmation and notification lifecycles. Bound total height including top offset, allow only body to scroll, and keep commands reachable with large text. Recalculate on configuration change.
- [ ] Run the same Gradle checks as Task 1, home-ui and overlay-ui, and existing affected instrumentation. Exercise the simulator waiting, destination before route, details, switch, collapse and stop with unobstructed Aceitar. Record device, font scale, what was actually exercised and any external dependency. Keep any real-offer timing separate.
- [ ] Commit the panel and checks, then submit both features for whole-branch review.
