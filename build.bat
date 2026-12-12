@echo off
chcp 65001 >nul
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
for %%p in ("%JAVA_HOME%" "%APPDATA%\.minecraft\runtime\java-runtime-delta" "C:\Program Files\Java\jdk-21" "C:\Program Files\Eclipse Adoptium\jdk-21") do (
    if exist "%%~p\bin\javac.exe" (
        "%%~p\bin\javac.exe" -version 2>&1 | findstr /B /L /C:"javac 21." >nul
        if not errorlevel 1 (
            set "JAVA_HOME=%%~p"
            goto :java_ok
        )
    )
)
echo JDK 21 required. Please set JAVA_HOME to your JDK 21 directory.
pause
exit /b 1

:java_ok
REM Use Gradle's default user cache or an explicit GRADLE_USER_HOME.
echo JAVA_HOME=%JAVA_HOME%
call "%~dp0gradlew.bat" build %*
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