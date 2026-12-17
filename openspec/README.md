# Спецификации SplitTimeZone

[План развития](../ROADMAP.ru.md) объясняет приоритеты. Здесь зафиксированы наблюдаемое поведение и критерии приёмки. Названия разделов и слова `SHALL`, `WHEN`, `THEN` относятся к синтаксису [OpenSpec](https://github.com/Fission-AI/OpenSpec).

## Что уже есть

[Контракт Android 2.0.0](specs/android-runtime/spec.md) описывает работу с Chrome и одним выходом. Ограничения установки, отладки и доступа к данным перечислены в [руководстве](../docs/operation.md).

## Что предлагается

[Расширение набора клиентов](changes/expand-client-platforms/proposal.md) реализовано частично. [Отчёт по релизам](../docs/release-2.1.ru.md) отделяет публичные пакеты от прототипов. Для оставшихся проверок выделены [Android](changes/verify-android-runtime/proposal.md), [браузеры](changes/verify-browser-clients/proposal.md) и [магазины](changes/verify-store-packages/proposal.md). [Архитектура](changes/expand-client-platforms/design.md) объясняет выбор общей кодовой базы. [Задачи](changes/expand-client-platforms/tasks.md) разделены по проверяемым результатам.

| Контракт | Что определяет |
| --- | --- |
| [Правила и выходы](changes/expand-client-platforms/specs/route-policy/spec.md) | Выбор правила, подтверждение маршрута, срок действия и отказ отдельного выхода |
| [Браузеры](changes/expand-client-platforms/specs/browser-clients/spec.md) | Разрешения, изоляция вкладок, границы поддержки и поведение без фоновой службы |
| [Командная строка](changes/expand-client-platforms/specs/cli/spec.md) | Автономные команды, формат ответа и коды завершения |
| [Распространение](changes/expand-client-platforms/specs/distribution/spec.md) | Независимые версии, состав пакетов, приёмка и подтверждение публикации |
| [Общие проверки](changes/expand-client-platforms/conformance.md) | Входные данные и ожидаемые решения для всех реализаций, затем проверки на устройствах |

## Как проверить спецификации

Из корня репозитория с установленным OpenSpec CLI 2.0.0 выполните следующие команды.

```sh
openspec validate --all --strict --no-interactive
openspec status --change expand-client-platforms
```

Валидация проверяет структуру документов. Для отметки о поддержке платформы нужны результаты тестов на конкретных версиях ОС, браузера и пакета. После реализации и приёмки перенесите изменения в основные спецификации через штатное архивирование OpenSpec.
