@echo off
setlocal

:: ============================
::  إعداد المسارات الرئيسية
:: ============================
set "PROJECT_DIR=C:\Users\ramy\Desktop\hospital system"
set "JDK_BIN=C:\Program Files\Java\jdk-21\bin"
set "JAVA_MODS=C:\Program Files\Java\jdk-21\jmods"
set "JFX_MODS=%PROJECT_DIR%\javafx-sdk-21\jmods"
set "JAR_FILE=%PROJECT_DIR%\hospital_system.jar"
set "LAUNCH4J=C:\Program Files (x86)\Launch4j\launch4j.exe"

echo.
echo === Checking required paths ===
echo.

:: ============================
::  فحص وجود المسارات
:: ============================

if exist "%PROJECT_DIR%" (
  echo [OK] Project folder found
) else (
  echo [ERROR] Project folder not found: "%PROJECT_DIR%"
)

if exist "%JDK_BIN%\javac.exe" (
  echo [OK] JDK found
) else (
  echo [ERROR] JDK not found at: "%JDK_BIN%"
)

if exist "%JAVA_MODS%" (
  echo [OK] JDK jmods found
) else (
  echo [ERROR] JDK jmods not found: "%JAVA_MODS%"
)

if exist "%JFX_MODS%" (
  echo [OK] JavaFX jmods found
) else (
  echo [ERROR] JavaFX jmods not found: "%JFX_MODS%"
)

if exist "%JAR_FILE%" (
  echo [OK] JAR file found
) else (
  echo [ERROR] JAR file not found: "%JAR_FILE%"
)

if exist "%LAUNCH4J%" (
  echo [OK] Launch4j found
) else (
  echo [ERROR] Launch4j not found at: "%LAUNCH4J%"
)

echo.
echo === ✅ Check complete ===
pause
