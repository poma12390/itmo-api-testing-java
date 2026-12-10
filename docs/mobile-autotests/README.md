# ДЗ №9. Автотесты Fossify Notes на Android

Fossify Notes — приложение для текстовых заметок и списков с локальным
хранением. Тестируется опубликованный APK версии 1.7.0 (build 13). Скрипт
сверяет SHA-256 перед установкой. Тесты написаны на Java 17 с UI Automator
2.3.0 и AndroidJUnit4. [Релиз приложения](https://github.com/FossifyOrg/Notes/releases/tag/1.7.0)

## Сценарии

| Тест | Действия | Ожидаемый результат |
| --- | --- | --- |
| MOB-01 | Создать две заметки со схожими названиями и разными текстами. Переключиться между ними, остановить процесс и открыть обе заметки снова. | Каждая заметка содержит свой текст. Кириллица, кавычки и переносы строк сохранились. |
| MOB-02 | Переименовать заметку с текстом и перезапустить приложение. | В списке есть новое название, прежнее отсутствует. Текст совпадает с исходным. |
| MOB-03 | Начать удаление, отменить его, открыть ту же заметку и подтвердить удаление. Перезапустить приложение. | При отмене заметка доступна с прежним текстом. После подтверждения исчезла только выбранная заметка. |
| MOB-04 | Добавить в список два пункта со схожими названиями, отметить первый и перезапустить приложение. | Отмечен первый пункт. Второй остался неотмеченным. |
| MOB-05 | Ввести черновик в активном редакторе и нажать Home. Вернуться в приложение и затем перезапустить его. | После Home рабочий экран Android сменяет редактор. При возврате и после перезапуска на экране тот же черновик. |

## Как устроены тесты

[NotesUiTest](../../mobile/android/src/androidTest/java/ru/itmo/mobile/NotesUiTest.java)
задаёт данные и сценарии. [NotesScreen](../../mobile/android/src/androidTest/java/ru/itmo/mobile/NotesScreen.java)
скрывает `BySelector`, ожидания и работу с диалогами. [NotesApp](../../mobile/android/src/androidTest/java/ru/itmo/mobile/NotesApp.java)
запускает приложение, отправляет его в фон и останавливает процесс. Перед каждым
тестом хранилище Fossify Notes на выделенном эмуляторе очищается через
`pm clear`. Все заметки и пункты создаются через интерфейс.

Селекторы используют полное имя ресурса и контекст. Например, карточка в
диалоге открытия ищется по ID контейнера и дочернему заголовку с точным
текстом. Состояние чекбокса проверяется внутри строки, найденной по точному
названию пункта. Диалоговые кнопки выбираются по системному ID и пакету
приложения. Для действий и проверок присутствия ожидается ровно один
подходящий элемент. Ожидания `Until` следят за состоянием интерфейса
до 10 секунд. [Документация UI Automator](https://developer.android.com/training/testing/other-components/ui-automator-legacy)

В MOB-05 клавиша Home уводит приложение в фон во время ввода. Тест ждёт,
пока пропадёт панель приложения, проверяет черновик после возврата и ещё раз
после `force-stop`. Так проверяется сохранение текста при прерывании.

## Запуск

Нужны JDK 17, Android SDK с платформой и Build Tools 35, ADB и чистый
эмулятор Android 35 с языком интерфейса English (United States). Скрипт
устанавливает APK и запускает `connectedDebugAndroidTest`.

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
mobile/android/run-tests.sh
```

Для одного сценария или при нескольких эмуляторах можно указать серийный номер
из `adb devices` и фильтр AndroidJUnitRunner.

```bash
ANDROID_SERIAL=emulator-5554 mobile/android/run-tests.sh \
  '-Pandroid.testInstrumentationRunnerArguments.class=ru.itmo.mobile.NotesUiTest#autosavesDraftWhenInterruptedByHome'
```

## Результаты и артефакты

Локальный прогон 10 декабря 2026 года на Pixel 6 (Android 15, API 35,
arm64-v8a) — **5 прошли, 0 упали, 0 пропущены**. JUnit зафиксировал
84,5 секунды на тесты. [JUnit XML](evidence/junit.xml) ·
[Параметры запуска](evidence/environment.txt) · [Журнал сценариев](evidence/scenarios.log)

| MOB-05 · Ввод черновика | После нажатия Home | После возврата |
| --- | --- | --- |
| <img src="evidence/editing.png" width="220" alt="Черновик и открытая клавиатура"> | <img src="evidence/launcher.png" width="220" alt="Рабочий экран Android"> | <img src="evidence/resumed.png" width="220" alt="Сохранённый черновик после возврата"> |

[Подтверждение удаления в MOB-03](evidence/delete-confirmation.png) ·
[Состояние чекбоксов после перезапуска в MOB-04](evidence/checklist.png)

В CI на Linux с KVM и эмулятором Pixel 6 (Android 15, API 35, x86_64)
**5 прошли, 0 упали, 0 пропущены**. JUnit зафиксировал 131,7 секунды на тесты.
[Прогон GitHub Actions](https://github.com/poma12390/itmo-api-testing-java/actions/runs/48641043152) ·
[JUnit XML из CI](evidence/ci-junit.xml) ·
[Скриншоты, логи и отчёты CI](https://github.com/poma12390/itmo-api-testing-java/actions/runs/48641043152/artifacts/16451919369)

[Workflow](../../.github/workflows/android-tests.yml) загружает артефакты
при любом результате запуска.

| Артефакт | Путь после локального прогона |
| --- | --- |
| Журналы Gradle, logcat и параметры устройства | `target/mobile-autotests/run.*/` |
| JUnit XML | `mobile/android/build/outputs/androidTest-results/connected/` |
| HTML-отчёт | `mobile/android/build/reports/androidTests/connected/` |
| Скриншоты и диагностика по тестам | `mobile/android/build/outputs/connected_android_test_additional_output/` |

[MobileEvidence](../../mobile/android/src/androidTest/java/ru/itmo/mobile/MobileEvidence.java)
снимает экран в контрольных точках и по завершении каждого теста. При
падении сохраняются экран, дерево интерфейса и стек ошибки. По тегу
`NotesE2E` в logcat можно найти имя теста, контрольные точки и результат.
