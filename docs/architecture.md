# Архитектура Mark

Mark — Android-приложение с чатом, общей для всех чатов коллекцией Notes и одноразовыми Reminders. Схемы описывают текущую реализацию в `src/`.

Миграция Compose завершена: единственная launcher Activity — `MainActivity`, тонкий `ComponentActivity`-host с `setContent { MarkApp(...) }`. Shell, Chat, Notes и модальные Settings используют Compose Material 3. Старого View-пути и XML-layouts в исходниках нет; неиспользуемый formatter напоминаний прежнего экрана Notes удалён. Редактор Notes прокручивается, чтобы действия сохранения и удаления оставались доступны на небольших экранах. Результаты проверки миграции записаны в [Compose 05](../.scratch/personal-assistant-memory-compose/issues/05-remove-view-ui-and-verify-compose-migration.md).

[MarkTheme](../src/presentation/MarkDesign.kt) задаёт палитру, типографику и формы для всей оболочки, включая диалог настроек. MarkApp выбирает системную, светлую или тёмную тему и передаёт экранам строки выбранного языка. MarkContent центрирует чат и заметки в области шириной до 720 dp. Оба экрана используют общие компоненты пустого состояния и сообщений о статусе.

В IntelliJ IDEA открой этот файл в Markdown Preview. Для отображения схем нужен Mermaid plugin: Settings → Plugins → Marketplace → Mermaid.

## Компоненты и зависимости

Сплошная стрелка означает зависимость или обращение к компоненту. Пунктирная стрелка «реализует» направлена от адаптера к интерфейсу. Ответы идут обратно по тем же связям. Однотипные репозитории и модели сгруппированы для читаемости.

```mermaid
flowchart TB
    subgraph presentation["src/presentation — интерфейс"]
        UI["MainActivity / MarkApp<br/>MarkTheme, Compose-экраны и ShellViewModel"]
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
        Recall["NoteRecall<br/>Каталог тегов и ранжированные страницы"]
        Repos["ChatRepository: get / listPage / updateExisting / delete<br/>NoteRepository: get / dueReminders<br/>SettingsRepository"]
        LLM["LlmGateway"]
        Titles["ChatTitleGenerator<br/>LlmChatTitleGenerator"]
        Delivery["ReminderDeliveryRepository"]
        Publisher["ReminderNotificationPublisher"]
        Queue["NotificationQueue"]
        Notifications["AppNotifications"]
    end

    subgraph adapters["src/adapters — реализации внешних границ"]
        Room["RoomBackedChatRepository<br/>RoomBackedNoteRepository<br/>RoomBackedSettingsRepository"]
        Routing["ProviderRoutingLlmGateway"]
        Groq["GroqLlmGateway"]
        Preview["LocalPreviewLlmGateway<br/>Шаблонные ответы"]
        DeliveryRoom["RoomReminderDeliveryRepository<br/>RoomNotificationQueue"]
        AndroidNotifications["AndroidAppNotifications"]
    end

    subgraph domain["src/domain — модель"]
        Models["Chat / Message / Note<br/>AppSettings / suggestedReplies"]
    end

    DB[("Room v4 / SQLite<br/>Payload и индексируемые поля")]
    API["Groq API<br/>Внешняя AI-модель"]

    CVM --> Chat
    NVM --> Notes
    SVM --> Settings
    Chat --> Titles
    Reminders --> Titles
    Titles --> LLM
    Reminders --> Delivery
    Publisher --> Queue
    Publisher --> Notifications
    DeliveryRoom -.->|реализует| Delivery
    DeliveryRoom -.->|реализует| Queue
    DeliveryRoom --> DB
    AndroidNotifications -.->|реализует| Notifications
    Chat --> Tools
    Chat --> Repos
    Chat --> LLM
    Notes --> Repos
    Settings --> Repos
    Settings --> Catalog
    Tools --> Repos
    Tools --> Recall
    Recall --> Repos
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

`AppBootstrap.openScope()` — единственное место сборки Room, репозиториев, LLM-шлюза, генератора названий и модулей приложения. `AppContainer` передаёт Chat, Notes и Settings в presentation. MainActivity удерживает контейнер во ViewModel при пересоздании Activity и закрывает его при окончательном освобождении. Каждый Worker открывает свой `AppScope` через ту же фабрику и закрывает его через `use`, независимо от UI. Регистрация фоновых задач находится в MainActivity, выполнение сценариев — в application-модулях.

Список моделей, порядок выбора по умолчанию, контекстное окно, признак preview, справочные квоты и параметры запросов находятся в [LlmModelCatalog](../src/application/LlmModelCatalog.kt). UI получает список через `SettingsService.availableModels()`, а адаптер использует параметры выбранной модели без скрытой подмены её ID. Ручной ввод других ID сохранён. `SettingsService` загружает и сохраняет выбранный ID без подмены, включая модели вне каталога. Локальный `Preview` остаётся отдельным провайдером с шаблонными ответами; признак preview у модели Groq означает статус модели у провайдера.

Presentation обращается к сервисам, а сервисы работают с хранилищем и AI через интерфейсы из application. Domain содержит данные и правила их изменения. Логирование (`AppLogger` / `LogcatAppLogger`), часы и генератор идентификаторов опущены на схеме.

Исходники: [сборка зависимостей](../src/app/AppBootstrap.kt), [интерфейсы](../src/application/Ports.kt), [модели](../src/domain/Models.kt), [Room](../src/adapters/RoomStorage.kt), [LLM-адаптеры](../src/adapters/LlmGateways.kt).

## Сообщение и инструменты AI

Ниже показан успешный сценарий обращения к Groq с необязательными вызовами инструментов. Если настройки неполны, сервис возвращает системное сообщение без основного запроса к AI. Каждое сообщение пользователя, включая нажатие предложенного ответа, проходит обычный цикл AI.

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
    Service->>Store: Загрузить один Chat по ID и AppSettings
    Note over Service: Добавить сообщение в историю Chat в памяти

    opt Первое сообщение в пользовательском Chat
        Service->>AI: Отдельный запрос названия Chat
        AI-->>Service: Короткое название или ошибка
    end

    Service->>Tools: currentNoteTags()
    Tools->>Store: Все текущие теги Notes
    Tools-->>Service: Актуальный каталог тегов
    Service->>AI: История, инструкция, каталог тегов и инструменты
    loop Пока AI запрашивает инструменты и лимит не исчерпан
        AI-->>Service: ToolCallRequest с аргументами
        Service->>Tools: execute(call)
        Tools->>Store: Поиск или изменение Notes
        Store-->>Tools: Результат
        Tools-->>Service: ToolExecutionCompleted
        Note over Service: Изменения видны в Chat, поиск скрыт
        Service->>Tools: Обновить каталог тегов
        Tools-->>Service: Все текущие теги
        Service->>AI: Контекст, текущие теги, результаты и оставшийся бюджет
    end
    AI-->>Service: AssistantReply(text, suggestedReplies)
    Service->>Store: Обновить существующий Chat с ответом и событиями
    Service-->>UI: ChatTurnResult
    UI-->>User: Текст и необязательные кнопки ответов
    opt Пользователь нажимает кнопку или пишет свой ответ
        User->>UI: Обычный текст ответа
        UI->>Service: sendMessage(chatId, text)
        Note over Service,AI: Новый обычный ход AI, без pending-действия
    end
```

Ассистент может завершить ход текстом и `suggestedReplies`. Groq-адаптер предоставляет `respond_with_options(text, replies)` и преобразует его вызов в `AssistantReply`, а не в действие Tool Bus. Адаптер добавляет его в запросы CHAT и REMINDER, включая итоговый запрос после восьми вызовов инструментов в чате. В CHAT_TITLE его нет. Допускаются 1–6 различных непустых ответов до 200 символов. Некорректный формат возвращает `LlmError`. Обычные ответы без вариантов сохранены.

`Message` хранит варианты вместе с текстом. Compose рисует вертикальный список кнопок внутри сообщения. Кнопки активны, только если сообщение ассистента последнее в чате и отправка не идёт; ViewModel также проверяет ID сообщения, принадлежность варианта и повторное нажатие. Кнопка отправляет свой текст обычным сообщением пользователя. Поле ввода позволяет ответить иначе или сменить тему. История, передаваемая модели, содержит и предложенные варианты.

Подтверждения и выбор заметки выполняет ассистент по истории разговора. Приложение больше не сохраняет и не исполняет pending-действия, не перехватывает yes/no/номера и не блокирует новый вопрос. Инструкция требует перед удалением назвать заметку, спросить согласие через варианты и дождаться ответа; программной проверки согласия больше нет. Неоднозначный legacy query возвращает ошибку для уточнения через модель. `expectedUpdatedAt` по-прежнему позволяет обнаружить устаревшее обновление.

**Хранение чатов.** Room хранит весь `Chat` в `chats.payload`, включая предложенные ответы. Формат чатов с прежними состояниями confirmation/choice несовместим с текущим.

Доступные инструменты: `list_note_tags`, `recall_notes`, `create_note`, `update_note`, `delete_note`, `create_reminder`, `close_reminder`. `search_notes` остаётся внутренним совместимым именем, но модели больше не предлагается. Полные Notes заранее в контекст не загружаются. Все актуальные теги автоматически передаются каждому запросу обычного разговора; содержимое каталога динамическое, без фиксированной таксономии. Истории других Chats в запрос не включаются. Preview возвращает шаблонный ответ без самостоятельных вызовов инструментов.

`NoteRecall` выполняет локальный лексический отбор: в режиме `broad` достаточно совпадения значимого слова в тексте/тегах или любого выбранного тега; `any`/`all` явно ограничивают результаты выбранными тегами. Баллы учитывают совпавшие теги, слова и точную фразу, затем сортировку по времени изменения и ID. Страницы содержат полный текст Notes, метаданные, общее число совпадений, `nextOffset` и `completeForQuery`. Стандартный размер — 10, максимум 50. Синонимы, переводы и смысловые связи подбирает Ассистент через несколько запросов; embeddings нет. Страницы читают живую коллекцию, не снимок.

Широкий поиск возвращает кандидатов для ответа и не выбирает цель изменения. Update/delete поддерживают `noteId`; старый `query` требует единственного совпадения подстроки, иначе возвращается ошибка для уточнения ассистентом. Update без `tags` сохраняет прежний список, с пустой строкой очищает. Необязательный `expectedUpdatedAt` проверяет актуальность до обновления. Теги нормализуются через `NoteTags` при записи, а каталог и поиск также нормализуют исторические данные при чтении. Последовательное создание точной нормализованной копии обычной Note возвращает существующую запись; смысловое сравнение остаётся задачей модели.

`AssistantChatService` разрешает до восьми вызовов инструментов и резервирует отдельный запрос итогового ответа без инструментов изменения и поиска, с доступным respond_with_options. Ошибка аргументов или отсутствующая цель возвращается модели в протоколе инструмента, позволяя исправить запрос. Непосредственный повтор известного успешного изменения не выполняется и не показывается повторно; после другого успешного изменения этот локальный кеш сбрасывается. Между ходами и процессами журнала идемпотентности нет. Ошибка AI или попытка девятого действия отображается системным сообщением о незавершённой работе.

`LlmRequest.purpose` выбирает инструкцию существующего сценария: `CHAT` для разговора, `REMINDER` для первого сообщения напоминания, `CHAT_TITLE` для названия. Обычный ответ пользователя в reminder-чате снова использует `CHAT`, независимо от origin. [AssistantInstructions](../src/adapters/AssistantInstructions.kt) загружает один из трёх утверждённых текстов из [ресурсов приложения](../src/application/resources/assistant-instructions/), подключённых через `main.resources`. Groq получает выбранный текст системным сообщением вместе с прежними датой, временем и часовым поясом. Тексты из `.scratch/` и `.agents/` во время работы не читаются. Reminder генерируется без инструментов работы с Notes, но может использовать respond_with_options; название генерируется без инструментов. Первоначальное подключение описано в [отдельной задаче](../.scratch/assistant-behavior/issues/01-connect-instructions.md); расширение памяти — в [решениях 14–16](../.scratch/personal-assistant-memory/memory-recall-design.md).

Исходники: [ChatViewModel](../src/presentation/ChatPresentation.kt), [оркестрация Chat](../src/application/AssistantChatService.kt), [инструменты](../src/application/AssistantToolBus.kt).

## Адресное хранилище и страницы чатов

`ChatRepository.get` и `NoteRepository.get` выбирают одну строку по первичному ключу и возвращают `null`, если объекта нет. Сервисы загрузки превращают отсутствие в `NoSuchElementException`; UI игнорирует неизвестный ID при выборе и переходе из уведомления. NotesService и изменения через Tool Bus используют адресное чтение. `SchedulingNoteRepository` передаёт чтения и выборки пачек хранилищу без перепланирования alarms.

Список чатов использует `ChatSummary`: ID, название, origin и время последнего изменения, без payload и истории. `ChatRepository.listPage` сортирует по времени и ID по убыванию, возвращает курсор следующей страницы. UI начинает с 30 записей, кнопка «More chats» / «Más chats» загружает следующие 30; порт допускает 1–100. Ошибка страницы сохраняет курсор для повтора. Создание/отправка обновляет первую страницу, а ответ от старого запроса подгрузки не заменяет обновлённый список. Выбранный по ID старый чат доступен и вне загруженных страниц. Создание чата подбирает свободный суффикс по индексированной выборке названий, не по всем историям.

```mermaid
sequenceDiagram
    participant UI as ChatViewModel
    participant Service as AssistantChatService
    participant Store as Room v4
    UI->>Service: listChats(limit=30, after)
    Service->>Store: SELECT поля summary, LIMIT 31, курсор времени и ID
    Store-->>Service: До 30 summary и nextCursor
    Service-->>UI: ChatPage без историй
    UI->>Service: loadChat(выбранный ID)
    Service->>Store: SELECT одну строку по ID
    Store-->>Service: Payload выбранного Chat
    Service-->>UI: Chat с историей
```

До первого релиза обе фабрики `MarkDatabase` (`create` и `createAtPath`) открывают только актуальную схему Room v4. Новая база создаётся сразу по описаниям сущностей. Миграций и автоматического удаления несовместимой базы нет. При несовместимости схемы или сериализованных объектов для разработки нужна чистая база.

В Notes индексируются состояние и время напоминания, в Chats — название и порядок по времени изменения и ID. Столбец origin хранит источник чата. Секунды и наносекунды хранятся отдельно. Репозитории сохраняют payload и скалярные поля одной операцией записи строки.

`list()` остаётся для полного чтения, где оно ещё требуется: поиск памяти, каталог тегов, проверка точного дубля, ручной список Notes и восстановление alarms. Обычная загрузка Chat/Note, список чатов и проверка наступивших reminders больше не используют полный список. Пагинация не является снимком: параллельное изменение ключа сортировки может изменить последующие страницы. История выбранного Chat по-прежнему хранится одним BLOB и загружается целиком.

Исходники: [порты](../src/application/Ports.kt), [типы запросов и страниц](../src/application/StorageQueries.kt), [Room](../src/adapters/RoomStorage.kt), [ADR 0006](adr/0006-indexed-storage-projections.md).

Подтверждённое удаление из бокового списка проходит через `ChatViewModel.deleteChat`, `AssistantChatService.deleteChat` и `ChatRepository.delete`. Room в одной транзакции удаляет строку чата с историей и запись из очереди уведомлений. Ключ завершённой доставки сохраняется для дедупликации напоминаний. Повторное удаление отсутствующего ID возвращает `false`. ViewModel удаляет элемент из загруженного списка, сохраняет выбор и черновик для другого чата и блокирует удаление во время отправки сообщения или подгрузки списка.

Создание нового чата во время отправки сохраняет блокировку удаления до завершения запроса. Для записи готового ответа `ChatRepository.updateExisting` выполняет один `UPDATE` по первичному ключу. Если чат успели удалить, запрос обновляет ноль строк, а сервис отбрасывает готовый ответ.

## Доставка напоминания и уведомление

Reminder — Note с `reminderTime` и состоянием `ACTIVE` или `DONE`. Две независимые задачи WorkManager проверяются примерно каждые 15 минут. `ReminderWorker` требует сеть и генерирует сообщения. `NotificationWorker` публикует сохранённую очередь без сетевого ограничения и без вызовов LLM. После генерации, включая ошибку, запрашивается одноразовая публикация очереди. Подтверждение разрешения в MainActivity также запускает её. Новая одноразовая задача заменяет ожидающую попытку, чтобы не ждать старого backoff, очередь остаётся в Room.

```mermaid
sequenceDiagram
    participant Generator as ReminderWorker
    participant Service as ReminderService
    participant Titles as ChatTitleGenerator
    participant AI as LlmGateway
    participant Store as Room
    participant Worker as NotificationWorker без сети
    participant Publisher as ReminderNotificationPublisher
    participant Platform as AppNotifications

    Generator->>Service: deliverDueReminders()
    loop Пачки по 50, продолжение по времени и ID
        Service->>Store: Наступившие ACTIVE с now и after
        Store-->>Service: До 50 Notes через индекс
        loop Каждая Note в пачке
            Service->>AI: Текст наступившего reminder
            AI-->>Service: AssistantReply(text, suggestedReplies)
            Service->>Titles: generateTitle(сообщение)
            Titles-->>Service: Название или локальный fallback
            Service->>Store: completeDelivery(noteId, reminderTime, chat)
            Note over Store: Одна транзакция, Chat, DONE, очередь и уникальный ключ
            Store-->>Service: Сохранено или срабатывание уже завершено / изменено
        end
    end
    Generator->>Worker: Запросить публикацию очереди
    Worker->>Publisher: publishPending()
    Publisher->>Store: Прочитать готовые уведомления
    Publisher->>Platform: show(notification)
    alt Android принял уведомление
        Platform-->>Publisher: SHOWN
        Publisher->>Store: acknowledge(notificationId)
    else Разрешение / канал выключены или ошибка
        Note over Publisher: Оставить запись в очереди для повтора
    end
```

`RoomReminderDeliveryRepository` внутри транзакции повторно проверяет существование Note, ACTIVE и неизменность времени срабатывания. Таблица `reminder_deliveries` имеет составной ключ `noteId + reminderTime`, защищая одно срабатывание от повторного сохранения. Запись Chat, изменение Note, очередь уведомления и ключ доставки откатываются вместе при любой ошибке. LLM и генерация названия выполняются до транзакции. Одновременные завершения через разные подключения сохраняют один Chat. Удалённое, закрытое, перенесённое или ещё не наступившее напоминание не завершается устаревшим результатом генерации.

`ChatTitleGenerator.generateTitle()` используется и первым сообщением пользовательского чата, и готовым ответом reminder. `LlmChatTitleGenerator` централизует запрос без инструментов, нормализацию и fallback из первых пяти слов. Preview и неполная конфигурация обходятся без сетевого запроса названия. Groq получает текущие дату, время и часовой пояс в каждом запросе.

`ReminderNotificationPublisher` зависит только от интерфейсов `NotificationQueue` и `AppNotifications`. `RoomNotificationQueue` управляет сохранённой очередью. `AndroidAppNotifications` отвечает за канал, разрешение, создание Android Notification и вызов NotificationManager, не знает о Room и LLM. Другая реализация AppNotifications подставляется при сборке модулей. При отказе или ошибке показа запись не подтверждается. Ошибка подтверждения оставляет тот же ID для повторной публикации. Android использует ID как tag и `onlyAlertOnce`, повтор заменяет уже отображаемое уведомление без второго сигнала.

`reminder_deliveries` хранит ключи завершённых доставок, а `reminder_notifications` — очередь уведомлений. ReminderService фиксирует границу `now` в начале вызова и читает наступившие ACTIVE пачками по 50 в порядке времени и ID. Курсор продвигается и при неуспехе LLM: неудачная Note остаётся ACTIVE для следующего запуска, но не закрывает доступ к дальнейшим пачкам. Это ограничение размера SQL-выборки, не общего числа обращений за Worker. DONE означает создание сообщения в чате, а не прочтение уведомления. Точное время фоновой работы зависит от Android, после force-stop нужен запуск приложения.

MainActivity один раз запрашивает `POST_NOTIFICATIONS` на Android 13+. Нажатие передаёт chat id через immutable PendingIntent с уникальным URI. `onCreate` / `onNewIntent` выбирают чат, закрывают Settings и возвращают экран Chat. Неизвестный chat id игнорируется.

Исходники: [ReminderService](../src/application/ReminderService.kt), [названия](../src/application/ChatTitleGenerator.kt), [публикация и интерфейсы](../src/application/ReminderNotifications.kt), [Android-адаптер](../src/adapters/AndroidAppNotifications.kt), [NotificationWorker](../src/app/NotificationWorker.kt), [Room](../src/adapters/RoomStorage.kt).

Схемы поддерживаются вручную. Обновляй документацию и соответствующие диаграммы только после завершения реализации изменений, по фактическому состоянию кода. На этапе планирования и во время незавершённой реализации схемы текущей архитектуры не обновляются.
