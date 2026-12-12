@echo off
REM ============================================================
REM  MyMahjong —— 一键构建（Windows）
REM
REM  本机默认 Java 是 26，而 Minecraft 1.20.6 + Loom 1.6 需要 Java 21，
REM  所以脚本自动去找一个 JDK 21：优先环境变量，其次启动器自带的
REM  Mojang 运行时（java-runtime-delta）。
REM ============================================================
setlocal enabledelayedexpansion
cd /d "%~dp0"

REM ---- 1. 选一个 JDK 21 ----
if defined JAVA_HOME (
    if exist "%JAVA_HOME%\bin\javac.exe" (
        echo [信息] 使用环境变量 JAVA_HOME: %JAVA_HOME%
        goto :java_ok
    )
)

set "CANDIDATES=%APPDATA%\.minecraft\runtime\java-runtime-delta;%USERPROFILE%\AppData\Roaming\.minecraft\runtime\java-runtime-delta;C:\Program Files\Java\jdk-21;C:\Program Files\Eclipse Adoptium\jdk-21"
for %%p in ("%CANDIDATES:;=" "%") do (
    if exist "%%~p\bin\javac.exe" (
        set "JAVA_HOME=%%~p"
        echo [信息] 自动找到 JDK 21: %%~p
        goto :java_ok
    )
)

echo [错误] 找不到 JDK 21。Minecraft 1.20.6 的模组必须用 Java 21 构建。
echo        请安装 JDK 21 后设置环境变量 JAVA_HOME，再重新运行本脚本。
echo        下载地址: https://adoptium.net/temurin/releases/?version=21
pause
exit /b 1

:java_ok
REM ---- 2. 把 Gradle 缓存放在项目内，避免污染用户目录 ----
set "GRADLE_USER_HOME=%~dp0.gradle"

REM ---- 3. 用 Gradle Wrapper 构建 ----
echo [信息] 使用 Gradle Wrapper 构建（首次会下载 Gradle 8.8 发行版）...
call "%~dp0gradlew.bat" build
if errorlevel 1 (
    echo.
    echo [失败] 构建出错，请看上面的日志。
    pause
    exit /b 1
)

echo.
echo ============================================================
echo  构建成功！产物在这里：
echo     build\libs\
echo.
echo  把里面的 jar 复制到 .minecraft\mods\ 就能进游戏了。
echo  （需要 Fabric Loader 0.15.11+ 与 Fabric API 0.100.0+1.20.6）
echo ============================================================
pause