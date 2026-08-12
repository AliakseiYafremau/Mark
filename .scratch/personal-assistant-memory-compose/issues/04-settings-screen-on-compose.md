# 04 — Settings screen on Compose

**What to build:** make the user able to open the centered Settings modal in the new Compose shell, change theme and locale immediately, and manage provider configuration through immediate-save supported-provider controls.

**Blocked by:** 01 — Compose app shell and host

**Status:** done

- [x] The Settings surface is rendered through Compose as a centered modal over the current Chat or Notes surface.
- [x] Theme and locale changes apply immediately from the Settings surface and remain global.
- [x] Provider selection, provider-specific model selection, and API key edits save immediately from the Settings surface.
- [x] The Settings surface exposes only supported providers and provider-specific supported models.
- [x] Provider-specific fields that are irrelevant to the selected provider are hidden.

Closure notes:
- Replaced the shell settings placeholder with a real Compose settings dialog backed by a dedicated `SettingsViewModel`.
- Applied theme and locale globally from saved settings, constrained provider and model choices to supported options, and hid irrelevant provider fields.
- Localized the updated shell, chat, notes, and settings labels through shared `Strings` usage and added a notes relocalization path.
- Verified with `JAVA_HOME=/opt/android-studio/jbr ./gradlew --no-daemon testDebugUnitTest --tests tests.unit.presentation.SettingsPresentationTest --tests tests.unit.presentation.ChatPresentationTest --tests tests.unit.presentation.NotePresentationTest --tests tests.unit.presentation.ShellViewModelTest` and `JAVA_HOME=/opt/android-studio/jbr ./gradlew --no-daemon testDebugUnitTest testReleaseUnitTest` on August 12, 2026.
