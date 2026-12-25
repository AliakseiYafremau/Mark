# Архитектура Mark

Mark — Android-приложение с чатом, общей для всех чатов коллекцией Notes и одноразовыми Reminders. Схемы описывают текущую реализацию в `src/`.

Миграция Compose завершена: единственная launcher Activity — `MainActivity`, тонкий `ComponentActivity`-host с `setContent { MarkApp(...) }`. Shell, Chat, Notes и модальные Settings используют Compose Material 3. Старого View-пути и XML-layouts в исходниках нет; неиспользуемый formatter напоминаний прежнего экрана Notes удалён. Редактор Notes прокручивается, чтобы действия сохранения и удаления оставались доступны на небольших экранах. Результаты проверки миграции записаны в [Compose 05](../.scratch/personal-assistant-memory-compose/issues/05-remove-view-ui-and-verify-compose-migration.md).

В IntelliJ IDEA открой этот файл в Markdown Preview. Для отображения схем нужен Mermaid plugin: Settings → Plugins → Marketplace → Mermaid.

## Компоненты и зависимости

Сплошная стрелка означает зависимость или обращение к компоненту. Пунктирная стрелка «реализует» направлена от адаптера к интерфейсу. Ответы идут обратно по тем же связям. Однотипные репозитории и модели сгруппированы для читаемости.

```mermaid
flowchart TB
    subgraph presentation["src/presentation — интерфейс"]
        UI["MainActivity / MarkApp<br/>Compose-экраны и ShellViewModel"]
        CVM["ChatViewModel"]
        NVM["NotesViewModel"]
        SVM["SettingsViewModel"]
        UI --> CVM
        UI --> NVM
        UI --> SVM
    end

    subgraph application["src/application — сценарии и интерфейсы"]
        Chat["AssistantChatService<br/>Чат и цикл вызовов AI"]
        Notes["NotesService<br/>Ручная работа с Notes"]
        Settings["SettingsService<br/>Настройки"]
        Catalog["LlmModelCatalog<br/>Модели и параметры запросов"]
        Reminders["ReminderService<br/>Доставка Reminders"]
        Tools["AssistantToolBus<br/>Поиск и изменение Notes"]
        Repos["ChatRepository<br/>NoteRepository<br/>SettingsRepository"]
        LLM["LlmGateway"]
    end

    subgraph adapters["src/adapters — реализации внешних границ"]
        Room["RoomBackedChatRepository<br/>RoomBackedNoteRepository<br/>RoomBackedSettingsRepository"]
        Routing["ProviderRoutingLlmGateway"]
        Groq["GroqLlmGateway"]
        Preview["LocalPreviewLlmGateway<br/>Шаблонные ответы"]
    end

    subgraph domain["src/domain — модель"]
        Models["Chat / Message / Note<br/>AppSettings / PendingInteraction"]
    end

    DB[("Room / SQLite<br/>Локальные данные")]
    API["Groq API<br/>Внешняя AI-модель"]

    CVM --> Chat
    NVM --> Notes
    SVM --> Settings
    Chat --> Tools
    Chat --> Repos
    Chat --> LLM
    Notes --> Repos
    Settings --> Repos
    Settings --> Catalog
    Tools --> Repos
    Reminders --> Repos
    Reminders --> LLM
    Chat --> Models
    Notes --> Models
    Settings --> Models
    Reminders --> Models
    Tools --> Models

    Room -.->|реализует| Repos
    Room --> DB
    Routing -.->|реализует| LLM
    Routing --> Groq
    Routing --> Preview
    Groq -->|HTTPS| API
    Groq --> Catalog
```

`src/app/AppBootstrap.kt` создаёт базу, адаптеры, часы (`SystemClock`), генератор идентификаторов (`UuidGenerator`) и сервисы. Один каталог моделей передаётся в `SettingsService` и `GroqLlmGateway`. Сохранённый выбор модели не изменяется автоматически при запуске или обновлении каталога. `AppContainer` передаёт три сервиса — Chat, Notes и Settings — в presentation. `MainActivity` запускает эту сборку и Compose-интерфейс. `AppBootstrap` регистрирует единственную периодическую задачу WorkManager. `ReminderWorker` собирает отдельный `ReminderService` вне UI-потока и закрывает свой экземпляр базы после обработки.

Список моделей, порядок выбора по умолчанию, контекстное окно, признак preview, справочные квоты и параметры запросов находятся в [LlmModelCatalog](../src/application/LlmModelCatalog.kt). UI получает список через `SettingsService.availableModels()`, а адаптер использует параметры выбранной модели без скрытой подмены её ID. Ручной ввод других ID сохранён. `SettingsService` загружает и сохраняет выбранный ID без подмены, включая модели вне каталога. Локальный `Preview` остаётся отдельным провайдером с шаблонными ответами; признак preview у модели Groq означает статус модели у провайдера.

Presentation обращается к сервисам, а сервисы работают с хранилищем и AI через интерфейсы из application. Domain содержит данные и правила их изменения. Логирование (`AppLogger` / `LogcatAppLogger`), часы и генератор идентификаторов опущены на схеме.

Исходники: [сборка зависимостей](../src/app/AppBootstrap.kt), [интерфейсы](../src/application/Ports.kt), [модели](../src/domain/Models.kt), [Room](../src/adapters/RoomStorage.kt), [LLM-адаптеры](../src/adapters/LlmGateways.kt).

## Сообщение и инструменты AI

Ниже показан успешный сценарий обращения к Groq с необязательными вызовами инструментов. Если настройки неполны, сервис возвращает системное сообщение без основного запроса к AI. Если Chat уже ожидает подтверждения или выбора Note, следующее сообщение обрабатывается кодом этого взаимодействия вместо обычного цикла AI.

```mermaid
sequenceDiagram
    actor User as Пользователь
    participant UI as ChatViewModel
    participant Service as AssistantChatService
    participant Store as Репозитории / Room
    participant AI as LlmGateway / Groq
    participant Tools as AssistantToolBus

    User->>UI: Отправить сообщение
    UI->>Service: sendMessage(chatId, text)
    Service->>Store: Загрузить Chat и AppSettings
    Note over Service: Добавить сообщение в историю Chat в памяти

    opt Первое сообщение в пользовательском Chat
        Service->>AI: Отдельный запрос названия Chat
        AI-->>Service: Короткое название или ошибка
    end

    Service->>AI: История текущего Chat, инструкция и описания инструментов
    loop Пока AI запрашивает инструменты и лимит не исчерпан
        AI-->>Service: ToolCallRequest с аргументами
        Service->>Tools: execute(call)
        Tools->>Store: Поиск или изменение Notes
        Store-->>Tools: Результат
        Tools-->>Service: ToolExecutionCompleted
        Note over Service: Изменения видны в Chat, поиск скрыт
        Service->>AI: Контекст и накопленные результаты инструментов
    end
    AI-->>Service: AssistantReply
    Service->>Store: Сохранить Chat с ответом и событиями
    Service-->>UI: ChatTurnResult
    UI-->>User: Обновлённая история
```

Если инструмент возвращает запрос подтверждения или выбора, цикл прерывается: сервис сохраняет `PendingInteraction` в Chat и показывает вопрос. Следующее сообщение разрешает ожидающее действие; удаление Note выполняется только после подтверждения. Ошибки AI и исчерпание лимита отображаются системными сообщениями.

Доступные инструменты: `search_notes`, `create_note`, `update_note`, `delete_note`, `create_reminder`, `close_reminder`. Notes не загружаются в контекст заранее: модель сама выбирает поиск. Сейчас поиск проверяет вхождение строки в текст или теги. Истории других Chats в запрос не включаются. Preview возвращает шаблонный ответ без внешнего запроса и без самостоятельных вызовов инструментов.

Исходники: [ChatViewModel](../src/presentation/ChatPresentation.kt), [оркестрация Chat](../src/application/AssistantChatService.kt), [инструменты](../src/application/AssistantToolBus.kt).

## Доставка напоминания

Reminder — это Note с `reminderTime` и состоянием `ACTIVE` или `DONE`. Диаграмма показывает успешную доставку при полной конфигурации AI.

```mermaid
sequenceDiagram
    participant Worker as ReminderWorker / WorkManager
    participant Service as ReminderService
    participant Store as Репозитории / Room
    participant AI as LlmGateway
    participant Notifications as AndroidReminderNotifications
    participant Android as Android NotificationManager

    Worker->>Service: deliverDueReminders()
    Service->>Store: Загрузить AppSettings и Notes
    Store-->>Service: Настройки и Notes
    loop Для каждой активной Note с наступившим reminderTime
        Service->>AI: Текст reminder без инструментов
        Note over AI: Groq получает локальные дату, время и часовой пояс
        alt Ответ получен
            AI-->>Service: Сообщение ассистента
            Service->>AI: Название по сообщению ассистента
            AI-->>Service: Название или ошибка
            Note over Service: При ошибке названия взять первые 5 слов сообщения
            Service->>Store: Транзакция, сохранить Chat и очередь уведомления
            Service->>Store: Сохранить Note как DONE
        else Ошибка, пустой ответ или неожиданный инструмент
            Note over Service: Оставить ACTIVE и исходное время, не создавать Chat
        end
    end
    Service-->>Worker: Доставленные и пропущенные reminders
    Worker->>Notifications: Опубликовать очередь Room
    alt Разрешение и канал включены
        Notifications->>Android: Уведомление с PendingIntent нужного чата
        Notifications->>Store: Удалить опубликованную запись очереди
    else Уведомления запрещены
        Note over Notifications: Очередь остаётся до следующей проверки
    end
    Note over Worker: При пропусках retry с линейным backoff от 15 минут
```

Проверка запускается единственной периодической задачей WorkManager с интервалом 15 минут и требованием доступной сети. Регистрация при сборке контейнера использует `KEEP`, поэтому повторный запуск Activity не создаёт вторую задачу и не сбрасывает backoff. Задача продолжает работать при закрытом приложении, Android может откладывать выполнение. После force-stop нужен запуск приложения. При неполной конфигурации reminders остаются активными. Исходное время Note не переносится при ошибке LLM. Точное время доставки не гарантируется. После успешной доставки публикуется системное уведомление при наличии разрешения и включённого канала.

Room v2 добавляет `reminder_notifications`. Сохранение нового reminder-чата и постановка уведомления в очередь выполняются одной транзакцией в `ChatDao`. Миграция v1→v2 сохраняет старые данные без рассылки уведомлений для существующих чатов. Уведомление использует канал `reminders`, tag по chat id и immutable PendingIntent с уникальным URI. После публикации запись очереди удаляется. При повторе после прерывания процесса тот же tag заменяет уведомление, `onlyAlertOnce` предотвращает повторный сигнал уже отображаемого уведомления.

MainActivity запрашивает `POST_NOTIFICATIONS` на Android 13+ при первом запуске. Выдача разрешения сразу запускает публикацию сохранённой очереди. Нажатие передаёт chat id через `ReminderChatNavigation`, а `onCreate` / `onNewIntent` выбирают чат, закрывают Settings и возвращают экран Chat. Неизвестный chat id игнорируется.

Исходники: [ReminderService](../src/application/ReminderService.kt), [уведомления](../src/adapters/AndroidReminderNotifications.kt), [переход в чат](../src/presentation/ReminderChatNavigation.kt), [Room](../src/adapters/RoomStorage.kt).

Схемы поддерживаются вручную. Обновляй документацию и соответствующие диаграммы только после завершения реализации изменений, по фактическому состоянию кода. На этапе планирования и во время незавершённой реализации схемы текущей архитектуры не обновляются.
