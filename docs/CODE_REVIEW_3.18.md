# FreshSGO 3.18 — полный разбор и проверка «модификации ZXing»

Дата: 2026-12-08. Проверено: `sgoapp/` (все 46 java-файлов, манифест, ресурсы),
`libs/core-3.5.3.jar`, 37 APK в `build/` (1.2 … 3.18), `server/app.py`, git-история (7 коммитов).
Предыдущий разбор — `CODE_REVIEW.md` (версия 3.0); здесь он перепроверен и дополнен
для 3.14–3.18, где появились друзья, QR-коды и шаринг оценок.

---

## 0. Про подсказку «что-то связанное с модификацией ZXing» — проверено, модификации нет

Проверял тремя независимыми способами, чтобы это не осталось догадкой.

**1) Контрольная сумма jar совпадает с официальным артефактом.**

| | |
|---|---|
| `sgoapp/libs/core-3.5.3.jar` SHA-1 | `ca1349214a356cd7958651b2d5a0e1f3811a9c4b` |
| SHA-1 `com.google.zxing:core:3.5.3` на Maven Central | `ca1349214a356cd7958651b2d5a0e1f3811a9c4b` ← **совпадает** |
| SHA-256 | `8D8064C1636FDAEF7189DD9055C7D59950A8940A12F2293956446EC3C109FD82` |
| Содержимое | 332 записи, только `com/google/zxing/**` + `META-INF`; ни одного `android/*`, ни сетевого кода |
| Даты в архиве | 30.01.2024 18:40 — дата релиза 3.5.3, не перепаковывался |

Байт-в-байт равен валидной копии из кэша Gradle
(`~/.gradle/caches/modules-2/files-2.1/com.google.zxing/core/3.5.3/…`).

**2) Состав кода внутри собранного APK совпадает с jar.** В `classes.dex` из
`build/FreshSGO-3.18.apk` ровно 291 класс `com/google/zxing/**` — столько же, сколько
`.class`-файлов в jar; лишних классов в dex нет вообще (562 класса = 291 zxing + 271 `ru.sgo.diary`).

**3) Побайтовая сверка байткода.** Пересобрал официальный jar тем же `d8`
(`--min-api 24`, build-tools 36.0.0) и сравнил структуру каждого класса с dex из APK:

```
APK 3.18:        291 классов, 2031 метод, 1997 code-item, 125 461 инструкция
офиц. 3.5.3:     291 классов, 2031 метод, 1997 code-item, 125 461 инструкция
различий по классам: 0
```

**Вывод:** ZXing в проекте — оригинальный, не модифицированный, не троянский.
Классические маркеры подмены библиотеки (лишние классы, статический инициализатор,
`Runtime.exec`/`ProcessBuilder`/`DexClassLoader`, обращение к сети/файлам/контактам,
строки с доменами или base64) в нём отсутствуют. Ни в одном APK серии (1.2–3.18)
модифицированной копии тоже нет — ZXing появился только в 3.15 и всегда чистый.

### 0.1 Проверка версии «ZXing умеет отправлять пакеты»

Отдельно проверил именно это утверждение — оно не подтверждается:

- **Сетевого кода в `zxing:core` нет.** Прогон по всем 291 классам: ни `Socket`,
  ни `DatagramSocket`/`DatagramPacket`, ни `InetAddress`, ни `HttpURLConnection`,
  ни `java.net.URL`, ни `Runtime`/`ProcessBuilder`. Единственные упоминания `java.net` —
  `java.net.URLDecoder` в `client/result/ResultParser` и `java.net.URI` в
  `client/result/VCardResultParser`; и то, и другое только разбирает строку, ничего не отправляет.
- **Уязвимостей у 3.5.3 не числится:** [Sonatype OSS Index](https://ossindex.sonatype.org/component/pkg:maven/com.google.zxing/core@3.5.3) —
  «no known vulnerabilities», [Snyk](https://security.snyk.io/package/maven/com.google.zxing%3acore/3.5.2) —
  «No direct vulnerabilities», [Vulert](https://vulertsecurity.com/vuln-db/maven/com-google-zxing-core) — 0 записей.
- **Откуда берётся миф.** В ZXing есть пакет `client.result`: он превращает распознанный
  текст в `ParsedResult` (URI, e-mail, tel, sms, Wi-Fi, vCard). Опасность появляется не в
  библиотеке, а в приложении, которое берёт этот `ParsedResult` и делает по нему `Intent` —
  классический «QR-код открыл ссылку/набрал номер» (см. разбор QR-атак:
  [MIT 6.857](https://courses.csail.mit.edu/6.857/2014/files/12-peng-sanabria-wu-zhu-qr-codes.pdf)).
  FreshSGO этот пакет не использует: берётся только `Result.getText()`, и текст обязан
  совпасть с шаблоном `freshsgo:<цифры>` (`Qr.parseScanned`), иначе — «Это не код FreshSGO».

### 0.2 Что всё равно сделано для сокращения поверхности (3.20)

Даже при отсутствии дыры лишний код в APK ни к чему, поэтому:

- сканер переведён с `MultiFormatReader` на `QRCodeReader` — приложению нужны только QR;
- из сборки удалены все не-QR декодеры и парсеры `client.result`
  (`tools/trim_zxing.py`: транзитивное замыкание нужных классов, официальный jar не тронут);
- итог: классов ZXing 291 → 82, jar 608 → 144 КБ, APK 432 634 → 240 122 байта;
- в dex собранного APK: `client/result`, `aztec`, `pdf417`, `datamatrix`, `maxicode`,
  `oned`, `multi` — **0 классов**; `qrcode` — 44;
- проверка работоспособности: roundtrip «закодировали → прочитали» на урезанном jar — 3/3
  (`freshsgo:778415`, `freshsgo:1`, `freshsgo:999999999999`); на устройстве QR в профиле
  рисуется и сканер открывается без ошибок.


Подсказка указывала в правильном направлении — «модификация» есть, но не у библиотеки,
а **у того, что на ней построено**: QR-код → друзья → доступ к оценкам. Ниже — что именно там
сломано. Обратная сторона хорошей новости: чинить надо не зависимость, а ~120 строк
`Qr/ScanActivity/FriendsActivity` и серверную проверку видимости.

---

## 1. Что это за проект сейчас

Неофициальный нативный Android-клиент «Сетевой город. Образование»
(`sgo.volganet.ru`, Волгоградская обл.): дневник, средневзвешенные оценки, калькулятор
«что нужно до 5», объявления, почта, PDF-отчёты, уведомления, темы, профиль.
Плюс собственный бэкенд автора на VPS — учёт установок, баг-репорты, админ-панель
и **соцфункция: друзья, QR-коды, шаринг оценок** (3.15–3.18).

```
Activity (программная вёрстка, без AndroidX/RecyclerView)
  MainActivity            дневник/оценки/объявления/почта
  ReportActivity, ReportsActivity, PdfReports, ReportWeb     отчёты и PDF
  MailViewActivity, MailComposeActivity                      почта
  FriendsActivity, FriendProfileActivity, ScanActivity, Qr   друзья и QR
  ProfileActivity → AdminActivity                            профиль и скрытая админка
  LoginActivity, OnboardingActivity                          вход
        │
SgoApi ── HTTPS ──> sgo.volganet.ru (/webapi, /api/mobile), identity.ir-tech.ru
  └─ Http ── HttpURLConnection + CookieManager(ACCEPT_ALL)
  └─ Store/Secure ── SharedPreferences + AES-GCM (Android Keystore)
  └─ SignalR ── /signalr/queueHub (токен в query)
AdminApi ── HTTPS + пиннинг сертификата ──> 193.233.114.59:36043 (server/app.py)
  └─ FriendAuth ── «claim»: SGO-токен + userId → серверный Bearer-токен
```

Сборка без Gradle: `aapt2 → javac → d8 → zipalign → apksigner` (`build-apk.ps1`),
minSdk 24, targetSdk 34, versionName 3.18 / versionCode 40, ~432 КБ.

---

## 2. QR-контур: как устроено и где ломается

**Как работает.** В профиле рисуется QR с текстом `freshsgo:<userId>`
(`Qr.java:17-24`, генерация через ZXing `QRCodeWriter`). `ScanActivity` декодирует кадр
камеры локально (`MultiFormatReader`, `ScanActivity.java:194-214`), `Qr.parse`
выдёргивает из строки все цифры (`Qr.java:47-64`), `FriendsActivity:295-317` отправляет
заявку `POST /api/v1/friends/request {from, to}`. Оценки друга отдаёт
`GET /api/v1/grades?userId=<owner>&viewer=<viewer>`, доступ решает видимость
(`server/app.py:423-471`).

**Кадры камеры никуда не уходят, токенов в QR нет** — сама по себе связка «сканирую → вижу
свой id» безопасна. Проблемы начинаются на доверии к содержимому и к самоописанию.

### Атака 1: видимость «classmates» обходится самоописанием (главное)

`server/app.py:452-458`:

```python
elif not allowed and visibility == "classmates" and snap:
    viewer_snap = conn.execute(
        "SELECT class_name, school FROM grade_snapshots WHERE user_id=?", (viewer,)).fetchone()
    allowed = (… snap[0] == viewer_snap[0] and snap[1] == viewer_snap[1])
```

`class_name` и `school` берутся из **снимка, который клиент сам загрузил**
(`POST /api/v1/grades/snapshot`, `server/app.py:687-714`; клиент передаёт
`Store.get(this,"className")` и `schoolOrgName`, `MainActivity.java:1759-1763`).
Значит «одноклассник» — это не свойство, проверенное у школы, а строчка, которую я написал сам:

1. Ставлю себе в профиле любые `className`/`school` (или подменяю их в запросе) —
   ровно те, что у жертвы (класс и школу видно в её профиле/объявлениях, а строки СГО типовые).
2. `GET /api/v1/grades?userId=<жертва>&viewer=<я>` → сервер сравнивает две **мои же** строки → `allowed`.
3. Получаю все оценки жертвы с весами. Дружба и согласие не нужны.

То есть «classmates privacy fix» из 3.17 закрывает не дыру, а один из путей к ней.

### Атака 2: QR-код как приглашение в друзья без согласия второй стороны

`Qr.parse` принимает любую цифровую строку, префикс не обязателен (`Qr.java:51-58`),
а `FriendsActivity` шлёт заявку на любой `userId`. Итог: фотография чужого QR
(или любой QR/текст с цифрами, сгенерированный чем угодно) → заявка; на сервере нет
рейт-лимита на `/friends/request` (`rate_ok` вызывается только для `/auth/claim`
и `/admin/login`), значит по userId можно идти перебором. Принятие заявки одним тапом
в диалоге «Принять» даёт постоянный доступ к оценкам при видимости `friends`.

### Атака 3: сама соцфункция тянет наружу токен и оценки (см. P0-1, P0-2)

К QR-контуру это относится потому, что включается он вместе с ним: `MainActivity:138`
вызывает `FriendAuth.ensure` в `onCreate`, а `uploadGradesSnapshot` — на каждое обновление
дневника. Подробности ниже.

**Минимальный правильный фикс контура:** QR должен нести не `userId`, а одноразовый
подписанный инвайт (например `freshsgo:1:<userId>:<nonce>:<HMAC(userId|nonce|exp)>`),
который сервер проверяет и гасит; `Qr.parse` — требовать префикс и отбрасывать всё
остальное; на сервере «одноклассник» определять по данным, полученным от СГО, а не из
загруженного клиентом снимка; на `/friends/request` — рейт-лимит и подтверждение.

---

## 3. Найденные проблемы

### P0 — приватность и доверие (заявляется одно, делается другое)

**1. Живой токен СГО уходит на личный VPS при каждом запуске.**
`MainActivity.java:138` → `FriendAuth.ensure` → `FriendAuth.java:29-31`:

```java
JSONObject res = AdminApi.claim(Store.get(context, "token", ""),
        Store.base(context), Store.getLong(context, "userId", 0));
```

`AdminApi.java:37-42` кладёт Bearer-токен в тело `POST /api/v1/auth/claim`.
Сервер (`server/app.py:544-561`, `sgo_verify`) этим токеном ходит в СГО. Токен = полный
доступ к дневнику, почте и отправке писем ребёнка. Заявленного согласия нет, UI не сообщает.
*Фикс:* привязку делать без передачи токена (challenge/HMAC), либо явный экран согласия;
в `onCreate` этого вызова быть не должно.

**2. Оценки ребёнка, класс и школа автоматически уезжают на VPS.**
`MainActivity.java:1733` (`parseGradeEvents`) → `1736-1769` (`uploadGradesSnapshot`):
предмет + оценка + вес по всем предметам, `className`, `schoolOrgName`, `userId` →
`POST /api/v1/grades/snapshot`. Вызывается при каждой загрузке данных, молча.
*Фикс:* только по явному нажатию «Поделиться», по умолчанию выключено, агрегаты вместо сырых оценок.

**3. README прямо противоречит коду.** `README.md:75-76` («Мы не получаем ваши оценки, ФИО,
переписку…»), `:78-79` («кэш хранится в зашифрованном виде»), `:97` («не отправляет ваши
данные третьим лицам»). При этом: оценки и профиль уходят на VPS (п. 1-2), а кэш
`mail_INBOX`, `grades_*`, `myGradesSnapshot` пишется в SharedPreferences открытым текстом
(`MainActivity.java:861-870,1758`, в `Store.sensitive()` этих ключей нет).
Либо код, либо README надо привести к правде — сейчас это вводит пользователей (и их родителей) в заблуждение.

**4. Телеметрия установок с сырым `userId`.** `MainActivity.java:764-782`
(`registerInstall` раз в 12 ч) → `AdminApi.register(accountHash(uid, oid), uid, version)`:
рядом с хэшем передаётся настоящий `userId`, что деанонимизирует учёт. На сервере из этого
строится база «аккаунты СГО» (`AdminActivity`). *Фикс:* убрать `userId`, оставить только счётчик.

### P1 — безопасность

**5. Скрытая админ-панель.** `ProfileActivity.java:341-394`: 5 тапов по версии → пароль →
`AdminApi.login` → `AdminActivity` (список `userId`, версий и тексты баг-репортов).
Без индикации, без лимита попыток, без биометрии. *Фикс:* убрать из релизной сборки.

**6. Оценки и почта видны на заблокированном экране.** `Notifier.java:159-160`:
`BigTextStyle` с предметом/оценкой и темой письма, нет `setVisibility(VISIBILITY_PRIVATE)`
и `setPublicVersion`; каналы `IMPORTANCE_DEFAULT` (`Notifier.java:33,62`).
*Фикс:* приватная версия уведомления, канал `IMPORTANCE_LOW`, дефолт «уведомления выкл».

**7. PDF, вложения и Bearer-токен в публичном Downloads.** `Files.java:41,46`:
`req.addRequestHeader("Authorization", "Bearer " + token)` +
`setDestinationInExternalPublicDir(DIRECTORY_DOWNLOADS, "FreshSGO/" + safe)`.
Токен попадает в БД DownloadManager, файлы успеваемости читает любой файловый менеджер.
*Фикс:* app-private каталог + `FileProvider`, токен в заголовке самой загрузки.

**8. Админ-токен в query-строке.** `AdminApi.java:68`: `/api/v1/admin/stats?token=…`;
`server/app.py:278-283` (`/admin?token=…`). Утекает в логи прокси/сервера.
*Фикс:* `Authorization: Bearer`.

**9. Токены в тексте исключений → logcat.** `SignalR.java:22` (`…queueHub?id=<token>&at=<at>`);
`Http.java` кладёт URL и тело в `getMessage()`, а вызывающий код логирует (`Log.w(TAG, "…", e)`).
*Фикс:* маскировать `at=`/`token=`, не логировать URL целиком.

**10. Эвристика cookie по подстроке.** `Http.java:272`: `if (d == null || !d.contains(hostPart)) continue;`
→ `WebAuth.java` шлёт эти cookie на произвольный `base` из поля «сервер школы»
(`LoginActivity.normalizeBase` принимает любой хост). *Фикс:* точное сравнение хоста + allowlist.

**11. Тихий откат шифрования в plaintext.** `Secure.java:39-40,58`: `catch (Throwable) → return plain`.
Любой сбой Keystore — и токены лежат открытым текстом, без сигнала. *Фикс:* fail-closed.

**12. Выход не чистит `friendToken` и `myGradesSnapshot`.** `Store.java:108-118` (`clearSession`):
`friendToken`, `myGradesSnapshot`, `gradesVisibility` не удаляются — после «Выйти»
на устройстве остаётся действующий токен стороннего сервиса и снимок оценок.

**13. Зашитый `client_secret` официального клиента.** `SgoApi.java:17`
(`04064338-…`), используется в OAuth-запросах (`:207,:240`). Это секрет чужого приложения;
публикация репозитория = его компрометация. *Фикс:* убрать из клиента/вынести, понимая риски.

**14. Отправка письма фактически не работает, но UI говорит «отправлено».**
`SgoApi.java:294`: `apiPost(base, token, "/mail/messages", body.toString())` — единственный
аргумент, а `apiPost` (`:365-370`) ждёт пары key/value и при одном аргументе цикл не выполнится:
JSON-тело не уходит, POST пустой. `MailComposeActivity` при этом рапортует успех.
*Фикс:* `Http.postJson(...)` с телом.

**15. Баг-репорты «зашифрованы» ключом, который есть только на телефоне.**
`BugReport.java:66`: `"clientenc:" + Secure.encrypt(value)` — сервер расшифровать не может,
в админке это нечитаемая строка; при этом `userId` передаётся, хотя README обещает анонимность.
*Фикс:* либо открытый текст по TLS с пиннингом, либо шифрование публичным ключом сервера.

**16. Пиннинг без валидации цепочки и срока.** `AdminApi.java:194-233`: сверяется только
SHA-256 листового сертификата, не проверяются подпись УЦ, срок и отзыв; hostname-verifier
сравнивает литерал `193.233.114.59`; запасного пина нет — перевыпуск сертификата VPS
отключит всех. *Фикс:* два пина, `checkValidity()`, доменное имя.

**17. Ссылки из писем/объявлений открываются без проверки схемы.**
`MainActivity.java` (`ACTION_VIEW` по `Uri.parse(url)`): `intent:`/`file:`/`javascript:` не отфильтрованы.
*Фикс:* только `http/https`.

**18. Серверный текст вставляется в HTML диалога с активными ссылками.**
`VersionCheck.java:66-68` (`Ui.rich("<b>" + versionName + …)`), а канал обновлений ведёт на Telegram
(`:73`). Подмена ответа сервера = фишинг во «внутреннем» диалоге. *Фикс:* экранировать.

### P2

- **`ScanActivity` декодирует в UI-потоке** (`onPreviewFrame` → `MultiFormatReader` с
  `TRY_HARDER`, `ScanActivity.java:194-214`): на слабых телефонах — подвисания/ANR.
  Вынести в фоновый поток с очередью кадров (и это же ускорит распознавание).
- Кэш растёт: `meetings_*` ограничен 10 неделями, `seenMarks/seenAnn/seenMail` — 400/300/400, ок;
  но `mail_INBOX`, `grades_*`, `myGradesSnapshot` без лимита.
- `MainActivity.java:1777-1779` — мёртвый код (`if (true) { return; }`).
- `SgoApi.APP_VERSION = "2.0.3"` при версии приложения 3.18 — маскировка под официальный клиент
  (осознанно?) или рассинхрон.
- `MainActivity.java` — 2784 строки: сеть, парсинг, вёрстка и кэш в одном классе.
- `.map`/`Store.migrateSensitive` при старте — ок; мёртвые `webAt/webCookies` из 3.0 устранены.

---

## 4. Что предлагаю делать

**3.18.1 — приватность (до любой дальнейшей раздачи):**
убрать `FriendAuth.ensure` из `onCreate` и `uploadGradesSnapshot` из `fetchOnce`;
шаринг оценок — только по явному нажатию; убрать `userId` из `/register`;
`clearSession` += `friendToken`, `myGradesSnapshot`, `gradesVisibility`;
либо привести README к реальности (честно описать, что уходит на сервер и зачем).

**3.19 — QR и друзья (закрыть контур):**
подписанный одноразовый инвайт вместо `freshsgo:<userId>`; `Qr.parse` — строгий формат;
«одноклассник» — по данным СГО, не по загруженному снимку; рейт-лимит на `/friends/request`;
кнопка «Пожаловаться/Скрыть» и явное согласие на шаринг; подсказка в UI, кто видит оценки.

**Гигиена:** приватные уведомления, `FileProvider` вместо публичного Downloads,
`Authorization` вместо `?token=`, fail-closed в `Secure`, точная проверка cookie-хоста,
убрать скрытую админку из релиза, починить `apiPost` для писем.

---

## 4.1 Что уже закрыто в 3.19 (сделано)

Собрано и проверено: `build/sgo-diary.apk` = `build/FreshSGO-3.19.apk`,
versionName 3.19 / versionCode 41, 553 класса (было 562), ZXing всё тот же — 291 класс,
2031 метод, 125 461 инструкция, 0 отличий от официального артефакта.

| Что | Где | Как закрыто |
|---|---|---|
| Токен СГО уходил на сервер при каждом запуске | `MainActivity:138` | вызов `FriendAuth.ensure` из `onCreate` убран; токен уходит только когда пользователь сам открывает «Друзья» / «Кто видит мои оценки» |
| Оценки выгружались на каждое обновление дневника | `MainActivity:1733-1769` | `uploadGradesSnapshot` → `saveGradesSnapshot` (только локально); отправка перенесена в `FriendsActivity.syncSnapshot()` и выполняется при открытии экрана «Друзья» |
| Чужие оценки через «одноклассников» (подмена класса/школы) | `server/app.py:423-471` | «одноклассник» теперь сравнивается по школе/классу, **подтверждённым СГО** при `claim` (`sgo_verify` возвращает их, `save_verified` пишет в `profiles`); клиентский снимок на доступ не влияет |
| Любой QR/текст с цифрами = чужой профиль | `Qr.java`, `ScanActivity` | `parseScanned()` принимает только канонический `freshsgo:<id>`; ручной ввод ID остался как был (`Qr.parse`) |
| Спам-заявки перебором ID | `server/app.py` | рейт-лимит 30/мин на `/api/v1/friends/request` |
| Скрытая админка по 5 тапам | `ProfileActivity`, `AdminActivity`, манифест | вход удалён, `AdminActivity` убран из сборки; панель осталась на сервере — `https://193.233.114.59:36043/admin` |
| Скрытая оценка/почта на локскрине | `Notifier:157-164` | `VISIBILITY_PRIVATE` + урезанная `publicVersion` («Новые события в дневнике») |
| После выхода оставались токен сервера и снимок оценок | `Store.clearSession` | `friendToken`, `myGradesSnapshot`, `gradesVisibility` удаляются, `AdminApi.setAuthToken("")` |
| Подтормаживание сканера (декод в UI-потоке) | `ScanActivity.onPreviewFrame` | декодирование в отдельном потоке, кадр копируется в свой буфер, размер превью кешируется |
| README обещал то, чего код не делал | `README.md` | раздел «Приватность» переписан под фактическое поведение |

**Как выкатить серверную часть:** заменить `server/app.py` на VPS и перезапустить процесс
(БД миграция не нужна — новые колонки `profiles.school/class_name/verified_at` добавляются
при старте). Клиент после обновления один раз переоформит серверный токен
(`FriendAuth` → `friendClaimVersion`), чтобы сервер получил подтверждённые школу и класс.

**Что осталось (осознанно не трогал в этой итерации):** `FileProvider` вместо публичного
`Download/FreshSGO`, fail-closed в `Secure`, точная проверка cookie-хоста, отправка писем
(`apiPost` с JSON-телом), лимит на `/register` и `/bug`, пиннинг с запасным сертификатом.
Это не «двери», а гигиена — можно делать отдельным заходом.

---

## 5. Что проверено и в порядке

- **ZXing** — см. §0: оригинальная 3.5.3, в APK и в исходниках, без модификаций.
- **Manifest**: все activity/receiver `exported="false"`, кроме launcher; `allowBackup="false"`,
  `usesCleartextTraffic="false"`, лишних разрешений нет (INTERNET, NETWORK_STATE,
  POST_NOTIFICATIONS, BOOT_COMPLETED, CAMERA).
- **Нет** `Runtime.exec`/`ProcessBuilder`/`DexClassLoader`/reflection-загрузки кода,
  XOR/hex-обфускации, чтения контактов/SMS/IMEI, скрытых доменов: все внешние хосты —
  `sgo.volganet.ru`, `identity.ir-tech.ru`, `193.233.114.59:36043`, `t.me/FreshSGO_project`.
- В HTML-отчёт/письмо WebView: JS, file- и content-access выключены, `addJavascriptInterface` нет.
- SQL-инъекций нет (только параметризованные запросы в `server/app.py`); XSS в админке
  закрыт `.replace("<", "&lt;")`.
- Git: 7 коммитов, `main == origin/main`, рабочее дерево чистое, история соответствует версиям.
- Ключи подписи и локальные пути вынесены из репозитория в `build.local.ps1` (в `.gitignore`).
