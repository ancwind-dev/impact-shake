# Impact Shake (Project Zomboid 42.23)

Тряска камеры при выстрелах, ударах в ближнем бою и полученном уроне.

## Почему старый мод перестал работать

Наш старый способ (Viewbob Java) подкладывал в папку игры свой `zombie/iso/IsoCamera.class` с методами
`GetDeferedX/SetDeferedXY`, а Lua через них двигал камеру. В 42.23 это сломано сразу в трёх местах:

1. **`projectzomboid.jar` теперь подписан** (`META-INF/PROJECTZ.SF`). JVM не даёт загрузить
   неподписанный класс в пакет `zombie.iso`, где остальные классы подписаны:
   `SecurityException: signer information does not match`. Подменить класс файлом больше нельзя.
2. Поля переименованы: `DeferedX` → `deferedX`, `Core.TileScale` → `tileScale`,
   `GameClient.bClient` → `client`, `getPlayerNum()` → `getIndex()` и т.д. Старый класс падал бы и сам.
3. Переводы теперь в JSON (`Translate/EN/IG_UI.json`), старые `IG_UI_EN.txt` игра не читает.

## Как теперь

- **Java-агент** (`java/`): маленький `impactshake-agent.jar`, подключается строкой
  `-javaagent:impactshake/impactshake-agent.jar` в `ProjectZomboid64.json` (так же, как pzopt).
  При запуске игры он добавляет в её `IsoCamera` несколько статических методов прямо в памяти;
  файлы игры не меняются, подпись не нарушается. Методы видны из Lua:
  - `IsoCamera.getShakeOffsetX(playerIndex)`, `IsoCamera.getShakeOffsetY(playerIndex)`
  - `IsoCamera.setShakeOffset(playerIndex, x, y)` — смещение камеры в тайлах (`PlayerCamera.deferedX/Y`;
    игра это поле только читает при отрисовке)
  - `IsoCamera.getImpactShakeVersion()`
  - старые `GetDeferedX/GetDeferedY/SetDeferedXY` — для совместимости с Viewbob
- **Lua-мод** (`mod/`): ловит события и трясёт камеру.
  - выстрел — `OnWeaponSwingHitPoint` (момент выстрела), сила по громкости оружия
    (`SoundRadius`): дробовик сильнее пистолета, с глушителем слабее; плюс короткая «отдача» назад;
  - удар — `OnWeaponHitCharacter`, только если попал; сильнее при большем уроне, толчок слабее;
  - урон по себе — резкое падение здоровья (зомби, падение, авария); кровотечение и голод не трясут.
  - тряска «trauma»-модель: события копят травму 0..1, она спадает, смещение = травма² × плавный шум.
  - мод трогает только свою долю смещения: если другой мод тоже двигает камеру (Viewbob), его доля сохраняется.
  - сплитскрин работает (у каждого игрока своя камера), в мультиплеере трясёт только свои выстрелы/удары.
- Настройки: **Options → Mods → Impact Shake** (вкл/выкл, общая сила и сила каждого вида, отдача).
- Без агента мод ничего не делает и один раз пишет над персонажем «патч камеры не установлен».

## Установка

Нужна JDK 25 только для сборки (у тебя: `%USERPROFILE%\tools\jdk-25`).

```powershell
.\java\build.ps1
```

```powershell
.\java\install.ps1
```

```powershell
.\deploy.ps1
```

1. `build.ps1` собирает `java\build\impactshake-agent.jar` и сразу тестирует его на настоящем
   `projectzomboid.jar`: агент патчит `IsoCamera`, затем Lua-код мода гоняется в Kahlua (Lua игры)
   с фейковым игроком — выстрел, удар, промах, урон, кровотечение, чужой выстрел, выключение, смерть.
2. `install.ps1` кладёт jar в `<игра>\impactshake\` и добавляет строку агента **в конец** `vmArgs`
   в `ProjectZomboid64.json` (бэкап: `ProjectZomboid64.json.impactshake-backup`). В конец — потому что
   pzopt тоже переписывает `IsoCamera` целиком: если наш агент стоит раньше, pzopt затирает наши методы.
   Откат: `.\java\install.ps1 -Uninstall`.
3. `deploy.ps1` проверяет Lua компилятором игры и копирует мод в `%USERPROFILE%\Zomboid\mods\ImpactShake`.
   `.\deploy.ps1 -Workshop` готовит копию для Steam Workshop (с jar и `install.ps1` в папке `camera-patch`).

**Другу**: нужен сам мод (Workshop или папка `mods`) и агент: скопировать ему
`java\build\impactshake-agent.jar` и `java\install.ps1` в одну папку и запустить там `install.ps1`
(JDK ему не нужна). Серверу агент не нужен.

После обновления игры, проверки файлов в Steam или переустановки pzopt строка агента может пропасть
(тогда в игре будет сообщение «патч не установлен») — снова запустить `install.ps1`.
Если игра обновится так, что поля камеры переименуют, `build.ps1` не соберётся — это сразу видно.

## Проверка в игре

- В консоли игры (`ProjectZomboid64ShowConsole.bat`) при запуске должно быть
  `ImpactShake agent: IsoCamera patched (version 1)`, а при входе в мир —
  `ImpactShake: camera patch found, shake active`.
- В debug-режиме в Lua-консоли: `ImpactShake.test()` или `ImpactShake.test(1)` — сильная тряска.
- Другие моды могут добавлять тряску: `ImpactShake.addShake(playerIndex, 0.5)`.

## Структура

```
mod/42/                       сам мод (mod.info, Lua, переводы EN/RU)
mod/common/                   обязательная для B42 папка
java/src/impactshake/         Agent.java (агент), CameraHooks.java (что делают методы)
java/test/                    AgentTest.java + ShakeStubs.lua/ShakeSim.lua (симуляция мода)
java/build.ps1, install.ps1   сборка+тест, установка/удаление агента
tools/LuaCheck.java           проверка Lua компилятором игры (из Hivelight)
deploy.ps1                    копирование мода в Zomboid\mods или Workshop
```

В репозитории нет:
- `java/build/` — собранного `impactshake-agent.jar`. Его делает `java\build.ps1`; чтобы отдать
  готовый jar без сборки, его удобно прикладывать к релизу на GitHub (Releases) вместе с `install.ps1`.
- `references/` — старых модов Viewbob, JDK и декомпилированного кода игры, по которым делался
  перенос на 42.23. Код игры выкладывать нельзя, а вместе это около 1 ГБ; папка остаётся только локально.
