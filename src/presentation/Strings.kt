package presentation

import domain.AppLocale

class Strings(private val locale: AppLocale) {
    fun text(key: String): String {
        return values.getValue(locale).getValue(key)
    }

    fun text(key: String, vararg args: String): String {
        var template = text(key)
        args.forEachIndexed { index, value ->
            template = template.replace("{$index}", value)
        }
        return template
    }

    fun locale(): AppLocale {
        return locale
    }

    companion object {
        private val values = mapOf(
            AppLocale.ENGLISH to mapOf(
                "app.title" to "Personal Assistant Memory",
                "tab.chat" to "Chat",
                "tab.notes" to "Notes",
                "tab.settings" to "Settings",
                "chat.list" to "Chats",
                "chat.new" to "New chat",
                "chat.title" to "Title",
                "chat.input" to "Message",
                "chat.send" to "Send",
                "chat.empty" to "No messages yet.",
                "chat.status.configured" to "Assistant uses the saved provider settings.",
                "chat.status.missing" to "Assistant needs a provider and its required settings in Settings.",
                "notes.list" to "Saved notes",
                "notes.empty" to "No notes yet.",
                "notes.new" to "New",
                "notes.edit" to "Edit note",
                "notes.save" to "Save",
                "notes.delete" to "Delete",
                "notes.text" to "Text",
                "notes.tags" to "Tags",
                "notes.source" to "Source",
                "notes.source.user" to "User",
                "notes.source.assistant" to "Assistant",
                "notes.reminder.time.value" to "Reminder: {0}",
                "notes.reminder.state.value" to "Reminder state: {0}",
                "notes.reminder.state.active" to "Active",
                "notes.reminder.state.done" to "Done",
                "settings.provider" to "Provider",
                "settings.model" to "Model",
                "settings.apiKey" to "API key",
                "settings.theme" to "Theme",
                "settings.locale" to "Locale",
                "settings.title" to "Settings",
                "settings.close" to "Close",
                "settings.save" to "Save settings",
                "settings.theme.system" to "System",
                "settings.theme.light" to "Light",
                "settings.theme.dark" to "Dark",
                "settings.locale.english" to "English",
                "settings.locale.spanish" to "Spanish",
                "settings.status.llmNotSaved" to "Theme and locale were saved. LLM settings were kept unchanged because the selected provider is incomplete.",
                "common.cancel" to "Cancel",
                "status.saved" to "Saved.",
            ),
            AppLocale.SPANISH to mapOf(
                "app.title" to "Memoria del Asistente Personal",
                "tab.chat" to "Chat",
                "tab.notes" to "Notas",
                "tab.settings" to "Ajustes",
                "chat.list" to "Chats",
                "chat.new" to "Nuevo chat",
                "chat.title" to "Titulo",
                "chat.input" to "Mensaje",
                "chat.send" to "Enviar",
                "chat.empty" to "Todavia no hay mensajes.",
                "chat.status.configured" to "El asistente usa la configuracion guardada del proveedor.",
                "chat.status.missing" to "El asistente necesita un proveedor y su configuracion requerida en Ajustes.",
                "notes.list" to "Notas guardadas",
                "notes.empty" to "Todavia no hay notas.",
                "notes.new" to "Nueva",
                "notes.edit" to "Editar nota",
                "notes.save" to "Guardar",
                "notes.delete" to "Eliminar",
                "notes.text" to "Texto",
                "notes.tags" to "Etiquetas",
                "notes.source" to "Origen",
                "notes.source.user" to "Usuario",
                "notes.source.assistant" to "Asistente",
                "notes.reminder.time.value" to "Recordatorio: {0}",
                "notes.reminder.state.value" to "Estado del recordatorio: {0}",
                "notes.reminder.state.active" to "Activo",
                "notes.reminder.state.done" to "Hecho",
                "settings.provider" to "Proveedor",
                "settings.model" to "Modelo",
                "settings.apiKey" to "Clave API",
                "settings.theme" to "Tema",
                "settings.locale" to "Idioma",
                "settings.title" to "Ajustes",
                "settings.close" to "Cerrar",
                "settings.save" to "Guardar ajustes",
                "settings.theme.system" to "Sistema",
                "settings.theme.light" to "Claro",
                "settings.theme.dark" to "Oscuro",
                "settings.locale.english" to "Ingles",
                "settings.locale.spanish" to "Espanol",
                "settings.status.llmNotSaved" to "Se guardaron el tema y el idioma. La configuracion LLM no cambio porque el proveedor seleccionado esta incompleto.",
                "common.cancel" to "Cancelar",
                "status.saved" to "Guardado.",
            ),
        )
    }
}
