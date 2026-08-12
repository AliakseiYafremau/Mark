## 1. Goal
Смерджить ветку `air/taste-skill-bfa1e635-1` в `main` и получить на `main` изменения task 12 без потери локальной истории и без блокировки из-за текущих untracked файлов.

## 2. Approach
Ветка `air/taste-skill-bfa1e635-1` находится строго поверх `main`: `main` (`f6f2b9ca7afc87e2b2bf78caad2addd33c640376`) является merge-base, а ветка добавляет один коммит `5eb7622524bfb68d9718b6ab04a86f81fcfb1ba8`. Поэтому нужен обычный merge в `main`, но сначала надо убрать локальные untracked `gradlew`, `gradlew.bat` и `gradle/`, потому что в ветке эти пути уже tracked и `git merge` откажется писать результат поверх них.

## 3. File Changes
Изменения придут из ветки `air/taste-skill-bfa1e635-1` относительно `main`:

- **Modify** `.scratch/personal-assistant-memory/issues/12-end-to-end-trust-and-behavior-hardening.md`
  - переводит issue 12 из `ready-for-agent` в `done`, закрывает checklist и добавляет closure notes.
- **Modify** `build.gradle.kts`
  - добавляет KSP, конфигурацию unit tests и зависимости для Room/MockK/Robolectric/JUnit.
- **Create** `docs/adr/0003-room-persistence-for-local-storage.md`
  - фиксирует ADR по переходу с file-backed хранения на Room.
- **Modify** `gradle.properties`
  - включает AndroidX и suppress для compileSdk 35.
- **Create** `gradle/wrapper/gradle-wrapper.jar`
  - добавляет Gradle wrapper binary.
- **Create** `gradle/wrapper/gradle-wrapper.properties`
  - добавляет конфигурацию wrapper.
- **Create** `gradlew`
  - добавляет Unix wrapper script; этот путь сейчас конфликтует с локальным untracked файлом на `main`.
- **Create** `gradlew.bat`
  - добавляет Windows wrapper script; этот путь сейчас конфликтует с локальным untracked файлом на `main`.
- **Modify** `run-tests.sh`
  - переключает verification path на `gradlew testDebugUnitTest testReleaseUnitTest` с локальным temp/gradle home.
- **Delete** `src/adapters/FileStorage.kt`
  - убирает file-backed storage adapter.
- **Delete** `src/adapters/Repositories.kt`
  - убирает прежние file-backed repository implementations.
- **Create** `src/adapters/RoomStorage.kt`
  - добавляет Room-backed persistence adapters.
- **Create** `src/adapters/SystemServices.kt`
  - добавляет platform/system integration для нового runtime wiring.
- **Modify** `src/app/AppBootstrap.kt`
  - переводит bootstrap на Room-backed repositories.
- **Modify** `src/presentation/MainActivity.kt`
  - подстраивает presentation/runtime под новую persistence wiring.
- **Delete** `tests/TestMain.kt`
  - убирает старый custom test entrypoint.
- **Create** `tests/integration/Task12RoomIntegrationTest.kt`
  - добавляет integration coverage для trust-critical flow task 12 на Room.
- **Modify** `tests/unit/application/ApplicationServicesTest.kt`
  - переписывает application-layer tests под JUnit/MockK и новый runtime/test setup.
- **Modify** `tests/unit/presentation/NotePresentationTest.kt`
  - переводит presentation test на JUnit assertions.

Дополнительно нужно обработать текущие локальные untracked пути на `main`, которые блокируют merge:

- **Delete before merge** `gradlew`
- **Delete before merge** `gradlew.bat`
- **Delete before merge** `gradle/`

## 4. Implementation Steps
### Task 1: Проверить preconditions на `main`
1. На ветке `main` подтвердить, что рабочее дерево не содержит tracked-изменений, кроме текущих untracked wrapper-файлов: `gradlew`, `gradlew.bat`, `gradle/`, `.air/plans/`.
2. Убедиться, что `air/taste-skill-bfa1e635-1` содержит один дополнительный коммит поверх `main` (`5eb7622524bfb68d9718b6ab04a86f81fcfb1ba8`) и что merge-base равен текущему `main` (`f6f2b9ca7afc87e2b2bf78caad2addd33c640376`).

### Task 2: Убрать blocker для merge
1. На `main` удалить локальные untracked `gradlew`, `gradlew.bat` и каталог `gradle/`, потому что ветка начинает трекать те же пути.
2. Не трогать `.air/plans/`, так как этот путь не пересекается с содержимым merge и не должен блокировать операцию.

### Task 3: Выполнить merge ветки
1. Из `main` выполнить `git merge air/taste-skill-bfa1e635-1`.
2. Если git всё же сообщит о конфликтах, проверить в первую очередь `.scratch/personal-assistant-memory/issues/12-end-to-end-trust-and-behavior-hardening.md`, `build.gradle.kts`, `run-tests.sh`, `src/app/AppBootstrap.kt`, `src/presentation/MainActivity.kt`, `tests/unit/application/ApplicationServicesTest.kt`, `tests/unit/presentation/NotePresentationTest.kt`, так как именно эти файлы меняются в обоих концах репозитория чаще всего.
3. Ожидаемый результат по истории: merge fast-forward не произойдёт, если пользователь захочет сохранить merge commit; по умолчанию обычный `git merge` либо создаст merge commit, либо можно использовать `--ff-only`, так как история линейная. Для минимального изменения истории предпочтителен `git merge --ff-only air/taste-skill-bfa1e635-1`.

### Task 4: Проверить итоговое состояние после merge
1. Убедиться, что `main` теперь указывает на `5eb7622524bfb68d9718b6ab04a86f81fcfb1ba8` при fast-forward merge.
2. Проверить наличие новых tracked файлов `docs/adr/0003-room-persistence-for-local-storage.md`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties`, `gradlew`, `gradlew.bat`, `src/adapters/RoomStorage.kt`, `src/adapters/SystemServices.kt`, `tests/integration/Task12RoomIntegrationTest.kt`.
3. Проверить отсутствие удалённых путей `src/adapters/FileStorage.kt`, `src/adapters/Repositories.kt`, `tests/TestMain.kt`.
4. Прочитать итоговые версии `.scratch/personal-assistant-memory/issues/12-end-to-end-trust-and-behavior-hardening.md`, `build.gradle.kts`, `run-tests.sh`, `src/app/AppBootstrap.kt`, `src/presentation/MainActivity.kt` и тестовых файлов, чтобы подтвердить, что рабочее дерево отражает содержимое merged commit.

## 5. Acceptance Criteria
- На ветке `main` отсутствуют merge blockers в виде локальных untracked `gradlew`, `gradlew.bat`, `gradle/`.
- `git merge --ff-only air/taste-skill-bfa1e635-1` завершается без ошибок.
- `git rev-parse HEAD` на `main` после merge равен `5eb7622524bfb68d9718b6ab04a86f81fcfb1ba8`.
- Файл `.scratch/personal-assistant-memory/issues/12-end-to-end-trust-and-behavior-hardening.md` содержит `Status: done` и closure section.
- Файл `build.gradle.kts` содержит KSP plugin, `androidx.room` dependencies и `testOptions { unitTests.isIncludeAndroidResources = true }`.
- В репозитории присутствуют `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties`, `gradlew`, `gradlew.bat` как tracked файлы.
- В репозитории отсутствуют `src/adapters/FileStorage.kt`, `src/adapters/Repositories.kt`, `tests/TestMain.kt`.
- В репозитории присутствует `tests/integration/Task12RoomIntegrationTest.kt`.
- `git status --short --branch` после merge не показывает неожиданных конфликтов или частично смерженных файлов.

## 6. Verification Steps
1. Выполнить `git status --short --branch` до и после удаления локальных wrapper-файлов.
2. Выполнить `git merge-base main air/taste-skill-bfa1e635-1` и `git rev-list --left-right --count main...air/taste-skill-bfa1e635-1` до merge.
3. Выполнить `git merge --ff-only air/taste-skill-bfa1e635-1`.
4. Выполнить `git rev-parse HEAD` и `git log --oneline --decorate --max-count=3` после merge.
5. Выполнить `git diff --name-status f6f2b9ca7afc87e2b2bf78caad2addd33c640376..HEAD` и убедиться, что список совпадает с ожидаемыми 19 файловыми изменениями.
6. Прочитать итоговые ключевые файлы: `.scratch/personal-assistant-memory/issues/12-end-to-end-trust-and-behavior-hardening.md`, `build.gradle.kts`, `run-tests.sh`, `src/app/AppBootstrap.kt`, `tests/integration/Task12RoomIntegrationTest.kt`.
7. При необходимости отдельно запустить `bash ./run-tests.sh`, но это уже post-merge verification и не часть самого merge-плана.

## 7. Risks & Mitigations
- **Risk:** merge упадёт на локальных untracked `gradlew`, `gradlew.bat`, `gradle/`.
  - **Mitigation:** удалить эти локальные пути перед merge; пользователь уже выбрал этот вариант.
- **Risk:** после merge изменится repo-level verification path, потому что `run-tests.sh` начинает зависеть от wrapper и Android/JVM test setup.
  - **Mitigation:** после merge явно проверить `run-tests.sh` и затем отдельно запустить его как post-merge verification.
- **Risk:** `gradle/wrapper/gradle-wrapper.jar` — бинарный файл, его нельзя содержательно проверить diff-ом через обычное чтение.
  - **Mitigation:** проверить, что файл присутствует и tracked в merged commit, а wrapper scripts ссылаются на стандартный wrapper layout.
- **Risk:** `.air/plans/` остаётся untracked после merge и может выглядеть как «грязное» рабочее дерево.
  - **Mitigation:** не смешивать это с merge-результатом; оценивать успех merge по HEAD, списку tracked-изменений и отсутствию merge conflict state.