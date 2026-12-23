@echo off
setlocal

set "APP_DIR=%~dp0"
set "JAR_FILE=%APP_DIR%JCSVEditor.jar"

where javaw >nul 2>nul
if %errorlevel% neq 0 (
    where java >nul 2>nul
    if %errorlevel% neq 0 (
        echo JCSVEditor requires Java 17 or newer.
        echo Please install Java 17+ ^(e.g. Eclipse Temurin^) or download the "-with-jre" standalone release.
        pause
        exit /b 1
    )
    start "" java -Xmx8g -jar "%JAR_FILE%" %*
    exit /b 0
)

start "" javaw -Xmx8g -jar "%JAR_FILE%" %*
endlocal
