# Impact Shake

Мод для **Project Zomboid (Build 42.23 и новее)**: камера трясётся, когда вы стреляете,
попадаете по врагу в ближнем бою или получаете урон.

- **Выстрелы:** чем громче оружие, тем сильнее тряска. Дробовик трясёт сильнее пистолета,
  оружие с глушителем — слабее. Камеру коротко толкает отдачей назад.
- **Удары:** трясёт только при попадании, сильный удар сильнее, толчок слабее.
- **Полученный урон:** атаки зомби, падения, аварии. Кровотечение и голод не трясут.
- Всё настраивается или выключается в игре. Языки: русский, английский.

> *English instructions are [below](#english).*

---

## Установка

> ⚠️ **Нужны обе части: сам мод и патч камеры.** Без патча мод ничего не делает:
> в игре камеру иначе не сдвинуть, а старый способ с заменой файлов игра с версии 42.23 больше не пускает.

### 1. Скачайте архив

Откройте раздел **[Releases](../../releases)** (справа на странице репозитория) и скачайте
`ImpactShake-v….zip` из последнего релиза.

> Зелёная кнопка **Code → Download ZIP** скачивает исходники — в них нет готового патча.
> Нужен архив именно из **Releases**.

Распакуйте архив. Внутри три вещи: папка `ImpactShake`, папка `camera-patch` и `HOW-TO-INSTALL.txt`.

### 2. Положите мод в папку модов

1. Нажмите `Win + R`, вставьте `%USERPROFILE%\Zomboid\mods` и нажмите Enter.
2. Скопируйте туда папку **`ImpactShake`** из архива.

Должен получиться путь `…\Zomboid\mods\ImpactShake\42\mod.info`.
Если вместо этого вышло `…\mods\ImpactShake\ImpactShake\…`, вы вложили папку в саму себя — поднимите её на уровень выше.

### 3. Установите патч камеры

1. **Закройте игру.**
2. Откройте папку `camera-patch` и **дважды щёлкните `Install.bat`**.
3. Должно появиться `ImpactShake camera patch installed` и `Done`. Нажмите любую клавишу, чтобы закрыть окно.

Установщик сам найдёт игру в любой библиотеке Steam.

### 4. Включите мод

Запустите игру **через Steam, как обычно**. В главном меню откройте **Моды**, включите **Impact Shake**
и загрузите или начните игру. Постреляйте — камера должна трястись.

### Обновление с прошлой версии

Скачайте новый архив, замените папку `ImpactShake` в папке модов и **снова запустите `Install.bat`** из нового
архива. Версии мода и патча должны совпадать: со старым патчем игра покажет «патч камеры не установлен или устарел».

---

## Настройки

**Настройки → Моды → Impact Shake**:

| Настройка | Что делает |
|---|---|
| Тряска камеры | включает и выключает всё |
| Общая сила | множитель для всего: 100 — обычная, 200 — вдвое сильнее, 0 — выключено |
| Тряска при выстрелах / Сила | выстрелы и их сила |
| Отдача | толчок камеры назад при выстреле |
| Тряска при ударах / Сила | удары в ближнем бою |
| Тряска при получении урона / Сила | когда бьют вас |

Настройки у каждого игрока свои.

---

## Если что-то не работает

**В игре над персонажем надпись «патч камеры не установлен или устарел».**
Патч не стоит, слетел или остался от прошлой версии мода. Так бывает после обновления мода или игры и после
«Проверки целостности файлов» в Steam. Закройте игру и снова запустите `Install.bat` из последнего архива.

**`Install.bat` пишет `No permission to write into the game folder`.**
Щёлкните `Install.bat` правой кнопкой → **Запуск от имени администратора**.

**Синее окно «Windows защитила ваш компьютер».**
Так Windows реагирует на любые скачанные `.bat`-файлы. Нажмите **Подробнее → Выполнить в любом случае**.

**`Install.bat` пишет `Project Zomboid … not found`.**
Установщик не нашёл игру сам. Тогда:

1. В Steam: правой кнопкой по Project Zomboid → **Управление → Просмотреть локальные файлы**.
   Откроется папка игры, в ней лежит `ProjectZomboid64.exe`.
2. Скопируйте путь из адресной строки Проводника.
3. Откройте PowerShell в папке `camera-patch` (`Shift` + правый клик по пустому месту → «Открыть окно PowerShell здесь»)
   и выполните, подставив свой путь:

   ```powershell
   powershell -ExecutionPolicy Bypass -File .\install.ps1 -GameDir "D:\SteamLibrary\steamapps\common\ProjectZomboid"
   ```

**Мод включён, патч стоит, а тряски нет.**
Проверьте, что в настройках мода включена «Тряска камеры» и «Общая сила» не равна 0.
Если не помогло, запустите игру через `ProjectZomboid64ShowConsole.bat` в папке игры.
При запуске должна быть строка `ImpactShake agent: IsoCamera patched`, а при входе в мир —
`ImpactShake: camera patch found, shake active`. Этот лог (`%USERPROFILE%\Zomboid\console.txt`)
пригодится, если будете писать об ошибке в [Issues](../../issues).

**Мультиплеер.**
Патч нужен каждому игроку, который хочет тряску. Серверу патч не нужен.
Каждый видит тряску только от своих выстрелов, ударов и полученного урона.

---

## Удаление

1. Закройте игру и дважды щёлкните **`Uninstall.bat`** в папке `camera-patch`.
2. Удалите папку `%USERPROFILE%\Zomboid\mods\ImpactShake`.

---

## Что делает патч с игрой

Файлы игры патч не заменяет и не меняет:

- кладёт один файл: `<папка игры>\impactshake\impactshake-agent.jar`;
- добавляет одну строку `-javaagent:impactshake/impactshake-agent.jar` в список `vmArgs`
  в `ProjectZomboid64.json` (это настройки запуска игры). Копия файла до изменения сохраняется рядом
  как `ProjectZomboid64.json.impactshake-backup`.

Это **Java-агент** — маленькая программа, которую игра загружает при запуске. Так же подключается,
например, pzopt. Агент меняет только классы камеры `IsoCamera` и `PlayerCamera` и три места, которые её центрируют, и только в памяти: добавляет несколько методов,
через которые мод сдвигает камеру, и применяет сдвиг, когда игра обновляет камеру. Если с ним что-то не так, игра просто запускается без тряски.
`Uninstall.bat` убирает и файл, и строку.

**Совместимость с pzopt:** проверена. Наш агент нарочно стоит в списке после pzopt, иначе pzopt стёр бы его методы.
Повторный запуск `Install.bat` всегда ставит его на нужное место. Обновление pzopt нашу строку не трогает.
С версии 1.1.1 учтена и опция pzopt «Fixed simulation interval»: раньше с ней персонажи при тряске дрожали бы
относительно земли.
С версии 1.1.4 тряска работает и с опциями «Keep picture», «Whole pixels» (`keepPicture`, `cameraWholePixels`) и
«Extra frames» (`extraFrames`). До неё с первыми двумя тряски не было совсем, а с третьей камера после выстрелов
оставалась чуть сдвинутой. Чтобы получить это исправление, запустите `Install.bat` из нового архива: оно в патче камеры,
а не в папке мода.

**Другие моды, которые двигают камеру** (например, плавное следование и дыхание камеры в SMB SHADOW): с версии 1.1.2
тряска прибавляется к их сдвигу, а потом вычитается. Раньше после тряски камера могла остаться сдвинутой.

**Linux / macOS:** установщик только для Windows. Вручную: положить `impactshake-agent.jar` в папку
`impactshake` внутри папки игры и добавить строку `"-javaagent:impactshake/impactshake-agent.jar"`
в конец `vmArgs` файла настроек запуска игры. На этих системах не проверялось.

---

## English

Camera shake for **Project Zomboid 42.23+** on gunshots, melee hits and damage taken.

> ⚠️ **You need both parts: the mod and the camera patch.** Without the patch the mod does nothing.

1. Download `ImpactShake-v….zip` from **[Releases](../../releases)**, not "Code → Download ZIP", which has no patch.
2. Copy the `ImpactShake` folder to `%USERPROFILE%\Zomboid\mods`
   (you should get `…\Zomboid\mods\ImpactShake\42\mod.info`).
3. Close the game, open `camera-patch`, double-click **`Install.bat`**. It finds the game in any Steam library.
   - "No permission": right-click `Install.bat` → *Run as administrator*.
   - "Windows protected your PC": *More info* → *Run anyway*.
   - Game not found: `powershell -ExecutionPolicy Bypass -File .\install.ps1 -GameDir "<game folder>"`.
4. Start the game through Steam, enable **Impact Shake** in *Mods*. Settings: *Options → Mods → Impact Shake*.

If the game shows "camera patch missing or outdated" (after a mod or game update, or Steam's file check), run
`Install.bat` from the latest archive again. To update the mod, replace its folder **and** run the new `Install.bat`.
To remove: `Uninstall.bat`, then delete the mod folder. The patch replaces no game file: it adds
`impactshake\impactshake-agent.jar` and one `-javaagent` line to `ProjectZomboid64.json`, which `Uninstall.bat` removes.
Every player who wants the shake needs it; a server does not.

---

## Для разработчиков

### Почему старый мод (Viewbob Java) перестал работать

Старый способ подкладывал в папку игры свой `zombie/iso/IsoCamera.class` с методами
`GetDeferedX/SetDeferedXY`, а Lua через них двигал камеру. В 42.23 это сломано сразу в трёх местах:

1. **`projectzomboid.jar` теперь подписан** (`META-INF/PROJECTZ.SF`). JVM не даёт загрузить
   неподписанный класс в пакет `zombie.iso`, где остальные классы подписаны:
   `SecurityException: signer information does not match`.
2. Поля переименованы: `DeferedX` → `deferedX`, `Core.TileScale` → `tileScale`,
   `GameClient.bClient` → `client`, `getPlayerNum()` → `getIndex()` и т.д.
3. Переводы теперь в JSON (`Translate/EN/IG_UI.json`), старые `IG_UI_EN.txt` игра не читает.

### Как устроено

- **Агент** (`java/src/impactshake/Agent.java`) через `java.lang.classfile` добавляет в `IsoCamera`
  статические методы-переходники в `CameraHooks`. `IsoCamera` открыт для Lua, поэтому методы видны как:
  - `IsoCamera.setShakeOffset(playerIndex, x, y)` — наша тряска в тайлах, `0, 0` — тряски нет. Патч сам прибавляет её
    к `PlayerCamera.deferedX/Y` (игра это поле только читает) и сам убирает;
  - `IsoCamera.getShakeOffsetX(playerIndex)`, `IsoCamera.getShakeOffsetY(playerIndex)` — тряска, заданная последней;
  - `IsoCamera.getImpactShakeVersion()` — версия патча. Мод требует не ниже `PATCH_VERSION` из `Shake.lua`;
    `VERSION` в `Agent.java` и `CameraHooks.java` поднимать при каждом изменении патча, а `PATCH_VERSION` — только если
    новый Lua не работает со старым патчем: иначе у тех, кто обновил одну папку мода, тряска пропадёт;
  - `GetDeferedX/GetDeferedY/SetDeferedXY` — для совместимости с Viewbob.

  Тряска ждёт в `CameraHooks` и попадает в камеру в `PlayerCamera.center()`: там игра считает позицию камеры.
  Мир рисуется с этой позицией, а персонажи — прямо с `deferedX/Y`. Если менять поле между обновлениями, они
  расходятся. В обычной игре камера обновляется каждый кадр, а с `simRateHz` из pzopt — нет.

  Вставка стоит не в самом начале `center()`, а перед вызовом `IsoCamera.getCameraCharacter()`: с `keepPicture` и
  `cameraWholePixels` pzopt первым делом обнуляет там `deferedX/Y` и стёр бы тряску.

  В начале `PlayerCamera.update()` прошлая тряска вычитается, ещё до `center()`. Моды вроде SMB SHADOW правят
  `center()` и должны увидеть там своё значение: иначе они примут нашу тряску за новую точку отсчёта, и камера уедет.

  `center()` вызывают и в обход `update()`: `MultiTextureFBO2` (каждый кадр, из `Core.StartFrame`), `SavefileThumbnail`
  и `VehicleSmooth` из pzopt. Там агент вычитает тряску прямо перед вызовом. Список — `CENTER_CALLERS` в `Agent.java`;
  если в новой версии игры появится ещё одно такое место, `AgentTest` его назовёт.

  С `extraFrames` `VehicleSmooth` ещё и запоминает `deferedX/Y` перед кадром, а после кадра возвращает. Тряска за это время
  меняется, поэтому агент подменяет там чтение и запись на `getPlainX/Y` и `setPlainX/Y`: они работают со сдвигом без тряски.

  Вставки именно в `PlayerCamera`: в обычной игре `IsoPlayer` сам вызывает `PlayerCamera.update()`, а
  `IsoCamera.update()` / `updateAll()` работают только на паузе и после смерти.
- **Lua** (`mod/42/media/lua/client/ImpactShake/`) работает по модели «trauma»:
  события копят травму 0..1, она спадает со временем, смещение = травма² × плавный шум + отдача.
  - выстрел — `OnWeaponSwingHitPoint`;
  - удар — `OnWeaponHitCharacter`;
  - урон — резкое падение `getOverallBodyHealth()`, кроме ускорения времени и сна.
- API для других модов: `ImpactShake.addShake(playerIndex, amount[, kickX, kickY])`.
  Тест из Lua-консоли (debug): `ImpactShake.test()`.

### Сборка

Нужны JDK 25+ (`IMPACTSHAKE_JDK`, `JAVA_HOME` или `%USERPROFILE%\tools\jdk-25`) и установленная игра.

| Команда | Что делает |
|---|---|
| `.\java\build.ps1` | собирает `java\build\impactshake-agent.jar` и тестирует его на настоящем `projectzomboid.jar`: агент патчит `IsoCamera`, затем Lua мода гоняется в Kahlua с фейковым игроком (выстрел, удар, промах, урон, кровотечение, ускорение, чужой выстрел, выключение, смерть) |
| `.\java\install.ps1` / `-Uninstall` | ставит или убирает агент в игре (то же, что `Install.bat`) |
| `.\deploy.ps1` | проверяет Lua компилятором игры и копирует мод в `%USERPROFILE%\Zomboid\mods` |
| `.\deploy.ps1 -Workshop` | готовит копию для Steam Workshop (с `camera-patch` внутри) |
| `.\package.ps1` | собирает архив для релиза `dist\ImpactShake-v<версия>.zip` |

Если игра обновится и поля камеры переименуют, `build.ps1` не соберётся, и это сразу будет видно.

### Выпуск релиза

1. Поднять `modversion` в `mod/42/mod.info`.
2. Запустить `.\package.ps1`.
3. На GitHub: **Releases → Draft a new release**, тег вида `v1.1.4`, прикрепить
   `dist\ImpactShake-v1.1.4.zip`, опубликовать.

### Структура

```
mod/42/                        сам мод (mod.info, Lua, переводы EN/RU)
mod/common/                    обязательная для B42 папка
java/src/impactshake/          Agent.java (агент), CameraHooks.java (что делают методы)
java/test/                     AgentTest.java + ShakeStubs.lua/ShakeSim.lua (симуляция мода)
java/build.ps1, install.ps1    сборка+тест, установка/удаление агента
java/Install.bat, Uninstall.bat  то же для игроков, двойным щелчком
release/HOW-TO-INSTALL.txt     краткая инструкция в архив релиза
tools/LuaCheck.java            проверка Lua компилятором игры
deploy.ps1, package.ps1        копирование мода, сборка архива релиза
```

В репозитории нет `java/build/` и `dist/`: это результаты сборки.
