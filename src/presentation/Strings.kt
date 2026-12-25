package presentation

import domain.AppLocale

class Strings(private val locale: AppLocale) {
    fun text(key: String): String {
        return values.getValue(locale).getValue(key)
    }

    companion object {
        private val values = mapOf(
            AppLocale.ENGLISH to mapOf(
                "tab.chat" to "Chat",
                "tab.notes" to "Notes",
                "tab.settings" to "Settings",
                "chat.list" to "Chats",
                "chat.new" to "New chat",
                "chat.input" to "Message",
                "chat.send" to "Send",
                "chat.empty" to "No messages yet.",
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
                "settings.provider" to "Provider",
                "settings.model" to "Model",
                "settings.apiKey" to "API key",
                "settings.theme" to "Theme",
                "settings.locale" to "Locale",
                "settings.title" to "Settings",
                "settings.close" to "Close",
                "settings.theme.system" to "System",
                "settings.theme.light" to "Light",
                "settings.theme.dark" to "Dark",
                "settings.locale.english" to "English",
                "settings.locale.spanish" to "Spanish",
                "common.cancel" to "Cancel",
                "status.saved" to "Saved.",
            ),
            AppLocale.SPANISH to mapOf(
                "tab.chat" to "Chat",
                "tab.notes" to "Notas",
                "tab.settings" to "Ajustes",
                "chat.list" to "Chats",
                "chat.new" to "Nuevo chat",
                "chat.input" to "Mensaje",
                "chat.send" to "Enviar",
                "chat.empty" to "Todavia no hay mensajes.",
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
                "settings.provider" to "Proveedor",
                "settings.model" to "Modelo",
                "settings.apiKey" to "Clave API",
                "settings.theme" to "Tema",
                "settings.locale" to "Idioma",
                "settings.title" to "Ajustes",
                "settings.close" to "Cerrar",
                "settings.theme.system" to "Sistema",
                "settings.theme.light" to "Claro",
                "settings.theme.dark" to "Oscuro",
                "settings.locale.english" to "Ingles",
                "settings.locale.spanish" to "Espanol",
                "common.cancel" to "Cancelar",
                "status.saved" to "Guardado.",
            ),
        )
    }
}
