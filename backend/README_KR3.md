# КР №3: запуск и API

## Docker: macOS и Windows

Нужны Docker Desktop с Compose и работающий демон. Из корня проекта перейдите в `ComputerService-main/backend`. На macOS в Terminal выполните `./start-compose.sh`, на Windows в PowerShell — `./start-compose.ps1`. Скрипт создаёт `.env` из `.env.example`, только если его ещё нет, и запускает сборку и сервисы с ожиданием healthcheck. Если политика PowerShell запрещает скрипты, запустите `powershell -ExecutionPolicy Bypass -File .\start-compose.ps1`. Статус: `docker compose ps`, журналы: `docker compose logs -f backend db`, остановка: `docker compose down` (том сохраняется). Не используйте `down -v`, если нужны данные.

Приложение: http://localhost:8080/; PostgreSQL: `localhost:55432`, БД `computer_service_kr3`, пользователь `computer_service`, пароль — `POSTGRES_PASSWORD` из `.env`. Оба порта привязаны к localhost. На чистом томе Flyway создаёт схему и 5 клиентов, 10 заявок. При перезапуске данные сохраняются.

Начальный администратор данного `.env`: `admin@example.test`, временный пароль `Aa1!c8121bb45da5bf70f84c19d88eef2124`. Bootstrap создаёт учётную запись только при её отсутствии: изменение `.env` не сбрасывает существующий пароль. При новом `.env` используйте значения `BOOTSTRAP_ADMIN_EMAIL` и `BOOTSTRAP_ADMIN_PASSWORD` из него. После первого входа пароль требуется сменить.

## Локальный Maven

Нужны Java 21, Maven и доступный PostgreSQL 17 с БД и учётными данными из `.env`. Например, можно отдельно запустить `docker compose up -d db`, затем запускать Java локально. Не запускайте одновременно локальный backend и контейнер backend на одном порту.

macOS:

```bash
cd ComputerService-main/backend
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
export PATH="$JAVA_HOME/bin:$PATH"
java -version
mvn test
mvn spring-boot:run
```

Windows PowerShell: установите JDK 21 и Maven, укажите фактический путь JDK, затем:

```powershell
cd ComputerService-main/backend
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
mvn test
mvn spring-boot:run
```

`application.yml` читает `.env` из текущего каталога. Для ручного PostgreSQL создайте базу и пользователя заранее. Проверка конфигурации без запуска контейнеров: `docker compose config --quiet`.

## Последовательный пример API

Команды рассчитаны на macOS/Linux или Git Bash под Windows, `curl`, `python3` и чистую БД. Выполняйте из `backend` в одной оболочке. Пароль берётся из `.env`, поэтому символ `!` безопасен. Повторный запуск после смены пароля требует входа с новым паролем; при повторном создании измените телефон, email и коды заявок. Ответы создающих запросов сохраняются в файлы. Не публикуйте их: ответ входа содержит токены.
PkS!0VeR67!^

```bash
BASE=http://localhost:8080
curl -fsS "$BASE/actuator/health"
ADMIN_EMAIL=$(sed -n 's/^BOOTSTRAP_ADMIN_EMAIL=//p' .env)
ADMIN_PASS=$(sed -n 's/^BOOTSTRAP_ADMIN_PASSWORD=//p' .env)
export ADMIN_EMAIL ADMIN_PASS
python3 -c 'import json,os; print(json.dumps({"email":os.environ["ADMIN_EMAIL"],"password":os.environ["ADMIN_PASS"],"clientType":"NATIVE"}))' > login.json
curl -fsS -H 'Content-Type: application/json' --data-binary @login.json "$BASE/api/auth/login" > auth.json
TOKEN=$(python3 -c 'import json; print(json.load(open("auth.json"))["accessToken"])')
# Только при первом входе; после смены выполните вход повторно.
curl -fsS -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"newPassword":"Permanent-Test123!"}' "$BASE/api/auth/change-initial-password"
ADMIN_PASS='Permanent-Test123!'; export ADMIN_PASS
python3 -c 'import json,os; print(json.dumps({"email":os.environ["ADMIN_EMAIL"],"password":os.environ["ADMIN_PASS"],"clientType":"NATIVE"}))' > login.json
curl -fsS -H 'Content-Type: application/json' --data-binary @login.json "$BASE/api/auth/login" > auth.json
TOKEN=$(python3 -c 'import json; print(json.load(open("auth.json"))["accessToken"])')
curl -fsS -H "Authorization: Bearer $TOKEN" "$BASE/api/auth/me"
```

Access действует 10 минут по настройке по умолчанию; при истечении войдите снова. Для браузера `clientType: WEB` refresh передаётся через HttpOnly cookie; пример выше использует NATIVE.

```bash
curl -fsS -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"fullName":"Иванов Иван Иванович","phone":"+79995550123","email":"demo123@gmail.com"}' "$BASE/api/clients" > client.json
CLIENT=$(python3 -c 'import json; print(json.load(open("client.json"))["id"])')
curl -fsS -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d "{\"externalId\":\"REQ-2026-9001\",\"clientId\":\"$CLIENT\",\"deviceType\":\"Ноутбук\",\"problemDescription\":\"Не включается\",\"status\":\"NEW\",\"priority\":\"HIGH\",\"cost\":0,\"warrantyRepair\":false,\"tags\":[\"питание\"]}" "$BASE/api/requests" > request.json
REQUEST=$(python3 -c 'import json; print(json.load(open("request.json"))["id"])')
# Поиск и сочетание условий: все условия в едином q.
curl -fsS -G -H "Authorization: Bearer $TOKEN" --data-urlencode 'q=REQ-2026-9001' "$BASE/api/requests"
curl -fsS -G -H "Authorization: Bearer $TOKEN" --data-urlencode 'q=status:NEW priority:HIGH minCost:0' --data-urlencode 'sort=createdAt,desc' "$BASE/api/requests"
# PUT требует текущую version из карточки; externalId неизменяем.
VERSION=$(python3 -c 'import json; print(json.load(open("request.json"))["version"])')
curl -fsS -X PUT -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d "{\"externalId\":\"REQ-2026-9001\",\"clientId\":\"$CLIENT\",\"deviceType\":\"Ноутбук\",\"problemDescription\":\"Диагностика\",\"status\":\"DIAGNOSTICS\",\"priority\":\"HIGH\",\"cost\":0,\"warrantyRepair\":false,\"tags\":[\"питание\"],\"version\":$VERSION}" "$BASE/api/requests/$REQUEST" > updated.json
curl -fsS -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d "{\"ids\":[\"$REQUEST\"],\"action\":\"ADD_TAG\",\"tag\":\"срочно\"}" "$BASE/api/requests/bulk"
curl -fsS -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"body":"Проверить блок питания","pinned":true}' "$BASE/api/requests/$REQUEST/notes" > note.json
curl -fsS -H "Authorization: Bearer $TOKEN" "$BASE/api/requests/$REQUEST/notes"
```

При редактировании клиента или заметки также передайте текущую `version` в JSON. После любого изменения снова получите карточку: устаревшая версия даёт 409. Bulk возвращает отдельно число успешных операций и ошибки по UUID.

```bash
# UTF-8 CSV, заголовки обязательны; отдельный код исключает дубликат.
cat > import.csv <<CSV
externalId,clientId,deviceType,problemDescription,status,priority,cost,warrantyRepair,tags
REQ-2026-9002,$CLIENT,Монитор,Нет изображения,NEW,NORMAL,0,false,экран
CSV
curl -fsS -H "Authorization: Bearer $TOKEN" -F 'file=@import.csv' "$BASE/api/requests/import/preview?mode=CREATE_ONLY"
curl -fsS -H "Authorization: Bearer $TOKEN" -F 'file=@import.csv' "$BASE/api/requests/import/apply?mode=CREATE_ONLY"
curl -fsS -G -H "Authorization: Bearer $TOKEN" --data-urlencode 'q=status:NEW' "$BASE/api/requests/export" -o export.csv
curl -fsS -H "Authorization: Bearer $TOKEN" "$BASE/api/analytics/summary"
curl -fsS -G -H "Authorization: Bearer $TOKEN" --data-urlencode 'q=REQUEST' "$BASE/api/admin/audit"
```

Preview не сохраняет строки; apply сохраняет допустимые строки по отдельности и сообщает ошибки. Возможен `mode=UPSERT_BY_EXTERNAL_ID`. Экспорт использует тот же `q`, что список. Ограничения CSV: 5 МБ и до 5000 строк. Удалите локальные `auth.json`, `login.json` и остальные файлы примера после демонстрации.

## Прогноз загруженности

В разделе «Аналитика» выберите 3, 7 или 14 дней. API принимает любой горизонт от 1 до 14 через `GET /api/analytics/forecast?days=7`. График объединяет последние две недели наблюдений и прогноз, таблица показывает ожидаемое число заявок и уровень нагрузки. Границы средней и высокой нагрузки составляют 40 и 75 %.

Миграция V3 создаёт 84 демонстрационных дня с недельной сезонностью. При запросе прогноза, переобучении и ежедневно в 23:59:59 UTC сервер обновляет строку текущего дня. Число поступлений и средняя стоимость относятся к созданным за сутки заявкам. В работе учитываются неархивные заявки в диагностике, ремонте и ожидании запчастей. Срочными считаются открытые неархивные заявки с приоритетом HIGH или URGENT. Индекс равен сумме удвоенного числа поступлений, полуторакратного числа заявок в работе и удвоенного числа срочных, с верхней границей 100 %. Текущий день содержит промежуточный снимок.

При первом прогнозе за сутки DJL обучает MLP 8 → 32 → 16 → 1 на последних 90 наблюдениях. Восемь входов включают синус и косинус дня недели, признак выходного, средние за 3 и 7 дней, значения вчера и неделю назад и линейный тренд. При пропуске снимка для лага используется последнее известное на ту дату значение. Скрытые слои используют ReLU. Adam минимизирует L2 за 60 эпох. Каждый следующий шаг использует предыдущие прогнозы. Количество заявок оценивается по отношению суммы поступлений к сумме процентов нагрузки на обучающем периоде. MSE измеряется на обучающих примерах в шкале 0–1.

Мастер (TECHNICIAN) и администратор могут вызвать `POST /api/analytics/forecast/retrain`. Новая модель хранится в памяти процесса. Успешное ручное обучение создаёт событие WORKLOAD_MODEL_RETRAINED.

Для локальной проверки выполните `mvn test` в каталоге backend с JDK 21. Maven загружает DJL 0.39.0, PyTorch CPU 2.7.1 и соответствующий JNI. Сборка выбирает нативную библиотеку для своей платформы, включая macOS ARM64 и Docker Linux ARM64/AMD64. Образ приложения использует Ubuntu с glibc. Каталог распаковки DJL по умолчанию — `/tmp/djl_cache`, путь можно задать через DJL_CACHE_DIR.
