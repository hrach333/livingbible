# Living Bible: заметки по релизной сборке

Этот файл нужен, чтобы спокойно повторить сборку `.deb` и `.rpm` и не забыть мелкие Linux-важности: описание, иконку, имя приложения и привязку окна к ярлыку в GNOME Dock.

## Что проверять перед релизом

Основная настройка релиза лежит в:

```text
composeApp/build.gradle.kts
```

Перед сборкой проверь:

```kotlin
packageName = "Living Bible"
packageVersion = "1.2.1"
description = "Приложение для чтения Библии с переводами, поиском и настройками отображения текста."
```

Для новой сборки лучше всегда поднимать `packageVersion`: например `1.2.1` -> `1.2.2`.
GNOME Software и установщики иногда кэшируют старые данные, поэтому новая версия помогает не видеть старое описание или старую иконку.

Также важны модули runtime:

```kotlin
modules("java.sql", "java.net.http", "java.prefs", "java.desktop")
```

Без `java.sql` SQLite может падать с ошибкой `java/sql/DriverManager`.
Без `java.net.http` могут не работать скачивания переводов.
Без `java.prefs` могут сломаться настройки.
Без `java.desktop` не будет работать desktop UI, проектор и файловые диалоги.

## Системные пакеты для сборки

На Pop!_OS / Ubuntu установи один раз:

```bash
sudo apt update
sudo apt install rpm
```

`rpm` нужен, чтобы `jpackage` мог собрать `.rpm`.

Полезно проверить:

```bash
which rpmbuild
```

Должно показать что-то вроде:

```text
/usr/bin/rpmbuild
```

## Обычная сборка

Из корня проекта:

```bash
./gradlew :composeApp:packageDeb :composeApp:packageRpm
```

Готовые файлы появляются здесь:

```text
composeApp/build/compose/binaries/main/deb/
composeApp/build/compose/binaries/main/rpm/
```

Пример для версии `1.2.1`:

```text
composeApp/build/compose/binaries/main/deb/livingbible_1.2.1_amd64.deb
composeApp/build/compose/binaries/main/rpm/livingbible-1.2.1-1.x86_64.rpm
```

## Сборка для Windows

Windows-пакет лучше собирать на Windows. `jpackage` обычно не собирает `.msi` корректно из Linux.

Перед сборкой установи:

- JDK 17 или 21.
- WiX Toolset, если `jpackage` попросит инструменты для `.msi`.

В PowerShell из корня проекта:

```powershell
.\gradlew.bat :composeApp:packageMsi
```

По умолчанию Linux-пакеты `deb`/`rpm` собираются с русским описанием. Windows `msi` и macOS `dmg` получают английское описание, потому что Windows-инструменты упаковки могут плохо принимать русское описание.

Если нужно принудительно выбрать язык описания:

```powershell
.\gradlew.bat :composeApp:packageMsi -PpackageDescriptionLanguage=en
.\gradlew.bat :composeApp:packageMsi -PpackageDescriptionLanguage=ru
```

Путь к JDK не хранится в общем `gradle.properties`, чтобы проект одинаково открывался на Windows, Linux и macOS. Обычно достаточно настроить `JAVA_HOME` в системе. Если нужен личный путь именно для одной машины, добавь его в пользовательский файл `%USERPROFILE%\.gradle\gradle.properties`, а не в файл проекта:

```properties
org.gradle.java.home=C:\\java\\jdk-21
```

Готовый файл будет здесь:

```text
composeApp\build\compose\binaries\main\msi\
```

Пример для версии `1.2.1`:

```text
composeApp\build\compose\binaries\main\msi\Living Bible-1.2.1.msi
```

Если нужна release-сборка с ProGuard:

```powershell
.\gradlew.bat :composeApp:packageReleaseMsi
```

Но если `packageReleaseMsi` падает на предупреждениях ProGuard из-за optional-классов VLCJ/SQLite, используй обычный `packageMsi`.

## Сборка для macOS

macOS-пакет лучше собирать на macOS. `.dmg` из Linux или Windows обычно не собирается через `jpackage`.

Перед сборкой установи:

- JDK 17 или 21.
- Xcode Command Line Tools, если macOS попросит системные инструменты.

Из корня проекта:

```bash
./gradlew :composeApp:packageDmg
```

Готовый файл будет здесь:

```text
composeApp/build/compose/binaries/main/dmg/
```

Пример для версии `1.2.1`:

```text
composeApp/build/compose/binaries/main/dmg/Living Bible-1.2.1.dmg
```

Если нужна release-сборка с ProGuard:

```bash
./gradlew :composeApp:packageReleaseDmg
```

Но если `packageReleaseDmg` падает на предупреждениях ProGuard из-за optional-классов VLCJ/SQLite, используй обычный `packageDmg`.

## Почему нужна правка StartupWMClass

В меню приложений всё может выглядеть красиво: `Living Bible` и правильная иконка.
Но после запуска GNOME Dock может показывать стандартную Java-иконку и имя вроде:

```text
com-example-livingbible-MainKt
```

Это происходит потому, что GNOME связывает открытое окно с `.desktop` ярлыком через поле `StartupWMClass`.

Для этого приложения фактический class окна:

```text
com-example-livingbible-MainKt
```

Поэтому внутри `.desktop` должно быть:

```ini
StartupNotify=true
StartupWMClass=com-example-livingbible-MainKt
```

`jpackage` генерирует `.desktop` без этого поля, поэтому после сборки пакеты нужно пропатчить.

## Правка DEB после сборки

Замени версию в переменной `VERSION`, если собираешь новую.

```bash
VERSION=1.2.1
PKG="composeApp/build/compose/binaries/main/deb/livingbible_${VERSION}_amd64.deb"
WORK="$(mktemp -d)"

dpkg-deb -R "$PKG" "$WORK/deb"

DESKTOP="$WORK/deb/opt/livingbible/lib/livingbible-Living_Bible.desktop"
sed -i '/^StartupNotify=/d;/^StartupWMClass=/d' "$DESKTOP"
sed -i '/^Categories=/a StartupNotify=true\nStartupWMClass=com-example-livingbible-MainKt' "$DESKTOP"

desktop-file-validate "$DESKTOP"
dpkg-deb -b "$WORK/deb" "$PKG"
rm -rf "$WORK"
```

Проверка:

```bash
TMP="$(mktemp -d)"
dpkg-deb -x "$PKG" "$TMP"
sed -n '1,120p' "$TMP/opt/livingbible/lib/livingbible-Living_Bible.desktop"
rm -rf "$TMP"
```

В выводе должны быть:

```ini
Name=Living Bible
Icon=/opt/livingbible/lib/Living_Bible.png
StartupNotify=true
StartupWMClass=com-example-livingbible-MainKt
```

## Правка RPM после сборки

Замени версию в переменной `VERSION`, если собираешь новую.

```bash
VERSION=1.2.1
SRC_RPM="composeApp/build/compose/binaries/main/rpm/livingbible-${VERSION}-1.x86_64.rpm"
WORK="$(mktemp -d)"

mkdir -p "$WORK/root" "$WORK/rpmbuild/BUILD" "$WORK/rpmbuild/RPMS" "$WORK/rpmbuild/SOURCES" "$WORK/rpmbuild/SPECS" "$WORK/rpmbuild/SRPMS"

(
  cd "$WORK/root"
  rpm2cpio "$OLDPWD/$SRC_RPM" | cpio -idm --quiet
)

DESKTOP="$WORK/root/opt/livingbible/lib/livingbible-Living_Bible.desktop"
sed -i '/^StartupNotify=/d;/^StartupWMClass=/d' "$DESKTOP"
sed -i '/^Categories=/a StartupNotify=true\nStartupWMClass=com-example-livingbible-MainKt' "$DESKTOP"
desktop-file-validate "$DESKTOP"

cat > "$WORK/rpmbuild/SPECS/livingbible.spec" <<EOF
Name: livingbible
Version: ${VERSION}
Release: 1
Summary: Living Bible
License: Proprietary
Group: Education
Vendor: LivingBible
BuildArch: x86_64
AutoReqProv: no
Requires: xdg-utils

%description
Приложение для чтения Библии с переводами, поиском и настройками отображения текста.

%prep

%build

%install
rm -rf %{buildroot}
mkdir -p %{buildroot}
cp -a $WORK/root/* %{buildroot}/

%post
xdg-desktop-menu install /opt/livingbible/lib/livingbible-Living_Bible.desktop || true

%preun
xdg-desktop-menu uninstall /opt/livingbible/lib/livingbible-Living_Bible.desktop || true

%files
/opt/livingbible
EOF

rpmbuild --define "_topdir $WORK/rpmbuild" --define "_build_id_links none" -bb "$WORK/rpmbuild/SPECS/livingbible.spec"
cp "$WORK/rpmbuild/RPMS/x86_64/livingbible-${VERSION}-1.x86_64.rpm" "$SRC_RPM"
rm -rf "$WORK"
```

Проверка:

```bash
TMP="$(mktemp -d)"
(
  cd "$TMP"
  rpm2cpio "$OLDPWD/$SRC_RPM" | cpio -idm --quiet
)
sed -n '1,120p' "$TMP/opt/livingbible/lib/livingbible-Living_Bible.desktop"
rm -rf "$TMP"
```

## Проверка metadata пакетов

DEB:

```bash
dpkg-deb -I composeApp/build/compose/binaries/main/deb/livingbible_1.2.1_amd64.deb
```

RPM:

```bash
rpm -qip composeApp/build/compose/binaries/main/rpm/livingbible-1.2.1-1.x86_64.rpm
```

Проверь, что описание на русском:

```text
Приложение для чтения Библии с переводами, поиском и настройками отображения текста.
```

## Установка и проверка на GNOME

Для `.deb`:

```bash
sudo apt install ./composeApp/build/compose/binaries/main/deb/livingbible_1.2.1_amd64.deb
```

Если открывал старую версию:

1. Закрой `Living Bible`.
2. Открепи старую синюю Java-иконку из Dock.
3. Установи новую версию.
4. Открой `Living Bible` из меню приложений.
5. Закрепи новую правильную иконку в Dock.

Если GNOME всё ещё показывает старое, иногда помогает выйти из сессии и войти обратно.

## Быстрая памятка

```bash
# 1. Поднять packageVersion в composeApp/build.gradle.kts

# 2. Собрать
./gradlew :composeApp:packageDeb :composeApp:packageRpm

# Windows, запускать на Windows
.\gradlew.bat :composeApp:packageMsi

# macOS, запускать на macOS
./gradlew :composeApp:packageDmg

# 3. Пропатчить StartupWMClass в DEB и RPM
# см. команды выше

# 4. Проверить .desktop внутри пакетов

# 5. Установить и открыть из меню Living Bible
```

## Short English Notes

Before release, bump `packageVersion` in `composeApp/build.gradle.kts`.

Build packages:

```bash
./gradlew :composeApp:packageDeb :composeApp:packageRpm
```

Linux runtime must include:

```kotlin
modules("java.sql", "java.net.http", "java.prefs", "java.desktop")
```

GNOME Dock needs this in the generated `.desktop` file:

```ini
StartupNotify=true
StartupWMClass=com-example-livingbible-MainKt
```

Without it, GNOME may show the default Java icon and the window class name instead of the nice `Living Bible` launcher.
