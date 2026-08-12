# 11 — Settings for LLM, Theme, and Locale

**What to build:** the user can configure API key, provider/model, global theme, and global locale from Settings.

**Blocked by:** 01 — Foundation for Chat, Notes, and Settings, 13 — UI Design Implementation

**Status:** done

- [x] The user can manage LLM credentials and provider/model selection.
- [x] The user can switch the global app theme from Settings.
- [x] The user can switch the global app locale from Settings.

## Closure Notes

- Task 11 stays limited to V1 Settings scope: provider/model/API key, global theme, and global locale only.
- The V1 provider list is `Preview` and `Groq`.
- Theme remains `System`, `Light`, or `Dark`, and locale remains `English` or `Spanish`.
- Theme and locale apply immediately after save.
- `Preview` hides the model input and remains complete without stored model or API key values.
- LLM settings are persisted per provider, so switching back to a provider restores its saved model and API key values.
- Theme and locale always save. If the selected non-Preview provider is incomplete, the previous valid LLM configuration is kept and Settings shows an explicit partial-save status message.
