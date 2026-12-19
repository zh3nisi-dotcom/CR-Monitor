# Правила репозитория · Repository rules

## Документация на трёх языках · Trilingual documentation

- `README.md` — короткое оглавление с абзацем на каждом языке и ссылками.
- `docs/README.ru.md`, `docs/README.en.md`, `docs/README.kk.md` — полные описания; при изменении функциональности обновлять **все три** одинаково по смыслу.
- `CHANGELOG.md` — каждая версия описывается тремя абзацами **RU**, **EN**, **KK**, новая версия сверху.
- `docs/GLOSSARY.md` — единый словарь терминов RU/EN/KK. Термины в интерфейсе (`src/kz/crmonitor/app/L.kt`) и документации переводить **только** по нему; новый термин сначала добавить в глоссарий (статус ⚠️, пока не проверен носителем).

All user-facing text is kept in Russian, English and Kazakh; terminology comes only from `docs/GLOSSARY.md`.

## Версии · Versions

- Номер версии меняется в `AndroidManifest.xml` (`versionCode` +1, `versionName`), `BaseActivity.VERSION` и переменной `VERSION` при запуске `tools/build.sh`.
- При выпуске обновить `version.json` (версия и ссылка на APK) — по нему приложения узнают о новой версии.
- APK кладётся в `releases/` с именем `ChessPing-vX.Y.Z.apk`.
- Ключ подписи в репозиторий **не** добавлять (`*.keystore` в `.gitignore`).

## Название · Name

- Приложение называется **ChessPing** (до v1.1.0 — CR Monitor). Внутренний идентификатор пакета `kz.crmonitor` и пакеты кода **не менять**: иначе новая версия не установится поверх старой.

## Код · Code

- `src/kz/crmonitor/core` — разбор страниц и HTTP, без зависимостей от Android; проверять на сохранённых страницах на JVM.
- `src/kz/crmonitor/app` — экраны (интерфейс строится в коде, без XML-разметки), уведомления, хранение.
- Разбор опирается на английские страницы (`lan=1`) и на навигацию сайта; номера разделов `art=` не зашивать там, где их можно взять из навигации.
- Нагрузка на сайт: не уменьшать паузы между запросами (`CrClient.minGapMs`).

## Лицензия · License

- Код под PolyForm Noncommercial 1.0.0 (`LICENSE.md`, строка `Required Notice` сверху). Сторонний код — в `LICENSES/` (Kotlin stdlib, Apache 2.0); добавляя библиотеку, добавлять её лицензию туда и строку в «О программе».
