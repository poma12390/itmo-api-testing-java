# ДЗ №8. Логи, трафик и UI мобильного приложения

Для части про Android использовал локальный макет профиля и Chromium с эмуляцией Pixel 7. Логи и трафик снял на стенде. Примеры UI взял из [условия](https://docs.google.com/document/d/1iXq6pgRoAm1Pd52p9iTbbfL5NgABqED3/).

## 1. Логи обновления профиля

Открыл профиль и нажал «Обновить профиль». Сразу после события `refresh` в журнале появились два запроса с тем же ID действия `refresh-003`.

| Запрос | Ответ | Что обновляет |
| --- | --- | --- |
| `GET /api/profile/42` | `200` | Имя и ID пользователя |
| `GET /api/profile/42/posts?limit=3` | `503 posts_unavailable` | Последние записи |

При открытии оба запроса вернули `200`. При обновлении стенд специально вернул `503` для записей. На экране остался прежний список и появилось сообщение об ошибке. Запрос счётчика уведомлений относится к отдельному событию `poll-002`. [Текстовый журнал](evidence/app.log) · [Экран после обновления](evidence/profile-refresh.png)

![Журнал с выделенными запросами обновления](evidence/profile-log.png)

## 2. HTTPS через прокси

| Клиент | Что видно в журнале прокси |
| --- | --- |
| Макет приложения | `CONNECT 127.0.0.1:8443 → 200`. Клиент зафиксировал `certificate pin mismatch` до отправки HTTP. |
| Мобильный браузер | `CONNECT → 200`, затем `GET /profile → 200` и `GET /api/profile/42 → 200`. Видно тело JSON. |

Прокси устанавливает два TLS-соединения и показывает клиенту свой сертификат. Браузер принял сертификат стенда по заданному исключению для его ключа. В клиенте обычная проверка доверия и имени хоста прошла, но хеш сертификата прокси отличался от закреплённого хеша сервера. Это имитация certificate pinning. В Android штатная настройка сверяет хеши открытых ключей цепочки. Для ВКонтакте pinning остаётся гипотезой: похожий результат даст политика приложения, которая исключает пользовательский CA из доверенных. [Журнал прокси](evidence/proxy.log) · [Charles SSL Proxying](https://www.charlesproxy.com/documentation/proxying/ssl-proxying/) · [Android Network Security Configuration](https://developer.android.com/privacy-and-security/security-config)

## 3. Примеры плохого UI

1. **WordSearch Unlimited.** Справа буквы и список слов сливаются с травой и деталями фотографии. Слева поле читается лучше, но зачёркнутые слова всё равно трудно разобрать. Это расходится с рекомендациями по контрасту. Помогут однотонная подложка и чёткая отметка найденных слов. [Android Accessibility](https://developer.android.com/design/ui/mobile/guides/foundations/accessibility) · [Apple Accessibility](https://developer.apple.com/design/human-interface-guidelines/accessibility)
2. **Форма входа.** Светло-серые подсказки плохо читаются, а постоянных подписей полей не видно. Все три кнопки одинаково заметны, поэтому основное действие теряется. Оставил бы контрастные подписи над полями и выделил вход, а регистрацию и восстановление пароля оформил как второстепенные действия. [Apple Text Fields](https://developer.apple.com/design/human-interface-guidelines/text-fields) · [Apple Buttons](https://developer.apple.com/design/human-interface-guidelines/buttons)
3. **myFavorites.** Плюс, минус, крестик и камера расположены вплотную друг к другу и перекрывают карточки. Сложно попасть в нужную кнопку и понять разницу между минусом и крестиком. Перенёс бы команды в меню карточки с подписями и достаточными зонами касания: ориентиры платформ — 44 × 44 pt на iOS и 48 × 48 dp на Android. По картинке видна тесная компоновка, размер самих зон нужно проверить в приложении. [Apple Buttons](https://developer.apple.com/design/human-interface-guidelines/buttons) · [Android Accessibility](https://developer.android.com/design/ui/mobile/guides/foundations/accessibility)

## 4. Push приходят только при открытом приложении

Сначала проверил бы, что пользователь видит на открытом экране. Если это баннер внутри приложения, событие может приходить через опрос API или WebSocket. Для фонового системного уведомления проверил бы разрешение `POST_NOTIFICATIONS` на Android 13+ и статус канала на Android 8+. Затем сверил бы токен, тип payload и журнал доставки. Например, для data-only сообщения обработчик должен сам опубликовать уведомление. Отправил бы тестовое сообщение с ID на одно устройство при открытом приложении, после сворачивания и с заблокированным экраном. Если сообщение получено, а системное уведомление отсутствует, проверил бы код показа и настройки канала. [Firebase Cloud Messaging](https://firebase.google.com/docs/cloud-messaging/android/receive-messages) · [Разрешение](https://developer.android.com/develop/ui/views/notifications/notification-permission) · [Каналы](https://developer.android.com/develop/ui/views/notifications/channels)

## Запуск стенда

```bash
python3 docs/mobile-testing/stand.py
```

Открыть `http://127.0.0.1:8088/`, нажать «Обновить профиль» и открыть `/logs` на том же порту. Для проверки клиента через прокси выполнить `curl -X POST http://127.0.0.1:8088/proxy-check`. Журналы сохраняются в `target/mobile-testing/`.

Для проверки браузера через тот же прокси запустить Chromium с этими параметрами и открыть ссылку из команды.

```bash
proxy_spki=$(openssl x509 -in target/mobile-testing/proxy.pem -pubkey -noout |
  openssl pkey -pubin -outform DER | openssl dgst -sha256 -binary | openssl base64 -A)
chromium --user-data-dir="$PWD/target/mobile-testing/chromium" \
  --proxy-server=http://127.0.0.1:8888 '--proxy-bypass-list=<-loopback>' \
  --ignore-certificate-errors-spki-list="$proxy_spki" https://127.0.0.1:8443/profile
```
