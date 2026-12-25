# 17 — Centralized Groq Model Catalog

**What to build:** replace the previous suggested models with GPT-OSS 120B, GPT-OSS 20B and Qwen 3.8 27B, and keep model definitions in one place so future replacements do not require changes across presentation and adapters.

**Blocked by:** None

**Status:** done

- [x] Settings suggest the three requested models; the first catalog entry is the default.
- [x] Model IDs, request settings, context metadata, preview status and reference free-tier quotas are defined in one catalog.
- [x] Preserve saved model IDs, including models outside the catalog; changes are made manually by the user.
- [x] Remove gateway-specific Llama remapping; preserve custom model IDs and the local Preview provider.
- [x] Test catalog replacement through settings, presentation and HTTP request serialization.

## Closure

Implemented on 2026-12-25. `LlmModelCatalog.groq` is the configuration source shared by `SettingsService` and `GroqLlmGateway` through application bootstrap. Model-specific constants no longer live in the UI or HTTP adapter. Catalog order determines the default for an empty selection. Saved IDs, including previous Llama models and inactive saved Groq settings, are preserved without automatic replacement. Blank/incomplete settings and custom model IDs retain their existing behavior.

All three configured models request `include_reasoning=false`; the adapter returns final content or typed tool calls. Catalog metadata describes context and free-tier limits, without introducing local rate limiting or context truncation. No automatic model selection, fallback or retry was added.

Automatic model migration and the retired-ID list were removed at the user's request. Startup no longer loads settings to trigger a migration. Tests cover preserving an out-of-catalog model across load, provider selection and save, plus the shared catalog and request settings.

Full regression check after this simplification passed on JDK 21 with Gradle 8.10: 44 debug tests and 44 release tests, zero failures, errors or skipped tests. Command: `JAVA_HOME=/home/aliaksei/.jdks/jbr-21.0.11 GRADLE_USER_HOME=/home/aliaksei/.gradle ./gradlew --offline --no-daemon testDebugUnitTest testReleaseUnitTest`. HTTP tests use a recording transport; no live Groq requests were made. Documentation links, Mermaid fences and `git diff --check` passed structural checks; Mermaid was not rendered.

Sources checked on 2026-12-25: [models](https://console.groq.com/docs/models), [rate limits](https://console.groq.com/docs/rate-limits), [reasoning response options](https://console.groq.com/docs/reasoning).
