@echo off
setlocal

set "PROJECT_DIR=%~dp0"
set "JAR_FILE=%PROJECT_DIR%hospital_system.jar"
set "DP_FILE=%PROJECT_DIR%dist\dp"
set "JDK_BIN=C:\Program Files\Java\jdk-21\bin"
set "JDK_JMODS=C:\Program Files\Java\jdk-21\jmods"
set "JAVAFX_JMODS=%PROJECT_DIR%javafx-sdk-21\jmods"
set "LAUNCH4J_JAR=C:\Program Files (x86)\Launch4j\launch4j.jar"
set "BUILD_DIR=%PROJECT_DIR%MyApp"
set "JRE_DIR=%BUILD_DIR%\jre"
set "EXE_FILE=%BUILD_DIR%\HospitalSystem.exe"
set "CONFIG_FILE=%BUILD_DIR%\launch4j_config.xml"
set "LOG_FILE=%PROJECT_DIR%launch4j.log"

echo ============================
echo === Cleaning old build...
echo ============================

if exist "%BUILD_DIR%" rd /s /q "%BUILD_DIR%"
if exist "%LOG_FILE%" del "%LOG_FILE%"

echo ============================
echo === Preparing build folder...
echo ============================

mkdir "%BUILD_DIR%"

echo === Copying JAR and resources...
copy "%JAR_FILE%" "%BUILD_DIR%\hospital_system.jar"
if exist "%PROJECT_DIR%lib" xcopy "%PROJECT_DIR%lib" "%BUILD_DIR%\lib" /E /I
if exist "%DP_FILE%" copy "%DP_FILE%" "%BUILD_DIR%\dp"

echo === Creating custom JRE with jlink...
"%JDK_BIN%\jlink.exe" ^
  --module-path "%JDK_JMODS%;%JAVAFX_JMODS%" ^
  --add-modules java.base,java.sql,javafx.base,javafx.graphics,javafx.controls,javafx.fxml ^
  --output "%JRE_DIR%" ^
  --strip-debug --compress=2 --no-header-files --no-man-pages

echo ============================
echo === Writing Launch4j config...
echo ============================

(
echo ^<launch4jConfig^>
echo   ^<dontWrapJar^>false^</dontWrapJar^>
echo   ^<headerType^>gui^</headerType^>
echo   ^<jar^>hospital_system.jar^</jar^>
echo   ^<outfile^>HospitalSystem.exe^</outfile^>
echo   ^<errTitle^>Hospital System^</errTitle^>
echo   ^<classPath^>
echo       ^<mainClass^>hospital.system.HospitalApp^</mainClass^>
echo   ^</classPath^>
echo   ^<jre^>
echo       ^<path^>jre^</path^>
echo       ^<bundledJre64Bit^>true^</bundledJre64Bit^>
echo       ^<minVersion^>21.0.0^</minVersion^>
echo   ^</jre^>
echo ^</launch4jConfig^>
) > "%CONFIG_FILE%"

echo === Running Launch4j...
"%JDK_BIN%\java.exe" -jar "%LAUNCH4J_JAR%" "%CONFIG_FILE%" > "%LOG_FILE%" 2>&1

if exist "%EXE_FILE%" (
  echo === ✅ Build complete: %EXE_FILE%
) else (
  echo === ❌ Build failed. Check %LOG_FILE%
)

pause
endlocal
