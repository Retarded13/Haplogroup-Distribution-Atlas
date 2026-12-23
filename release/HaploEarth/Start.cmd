@echo off
setlocal
pushd "%~dp0"
set "JAVA_EXE="
call :candidate "%~dp0runtime\bin\java.exe"
if defined JAVA_HOME call :candidate "%JAVA_HOME%\bin\java.exe"
for /f "delims=" %%J in ('where java.exe 2^>nul') do call :candidate "%%J"
for /d %%D in ("%ProgramFiles%\Eclipse Adoptium\jdk-*" "%ProgramFiles%\Java\jdk-*" "%ProgramFiles%\Microsoft\jdk-*") do call :candidate "%%D\bin\java.exe"
for /d %%D in ("%ProgramFiles%\JetBrains\IntelliJIdea*" "%ProgramFiles%\JetBrains\IntelliJ IDEA*") do call :candidate "%%D\jbr\bin\java.exe"
call :candidate "%ProgramFiles%\Apache NetBeans\jdk\bin\java.exe"
if not defined JAVA_EXE (
    echo Haplo Earth requires Java 25 or newer. Install a 64-bit JDK or set JAVA_HOME.
    popd
    pause
    exit /b 1
)
"%JAVA_EXE%" --enable-native-access=javafx.graphics --module-path "lib" --add-modules javafx.controls -cp "HaploEarth.jar;lib/*" haploearth.HaploEarthApp
set "RESULT=%errorlevel%"
if not "%RESULT%"=="0" pause
popd
exit /b %RESULT%

:candidate
if defined JAVA_EXE exit /b
if not exist "%~1" exit /b
set "JAVA_INFO=%TEMP%\haplo-java-%RANDOM%-%RANDOM%.txt"
"%~1" -XshowSettings:properties -version >"%JAVA_INFO%" 2>&1
for /f "usebackq tokens=3" %%V in (`findstr /B /C:"    java.specification.version =" "%JAVA_INFO%"`) do if %%V GEQ 25 set "JAVA_EXE=%~1"
del "%JAVA_INFO%"
exit /b
