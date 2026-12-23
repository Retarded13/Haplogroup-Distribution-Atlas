@echo off
setlocal
pushd "%~dp0"
set "MVN_CMD="
for /f "delims=" %%M in ('where mvn.cmd 2^>nul') do if not defined MVN_CMD set "MVN_CMD=%%M"
if not defined MVN_CMD if exist ".tools\apache-maven-3.9.9\bin\mvn.cmd" set "MVN_CMD=%CD%\.tools\apache-maven-3.9.9\bin\mvn.cmd"
if not defined MVN_CMD if exist "%ProgramFiles%\Apache NetBeans\java\maven\bin\mvn.cmd" set "MVN_CMD=%ProgramFiles%\Apache NetBeans\java\maven\bin\mvn.cmd"
if not defined JAVA_HOME if exist "%ProgramFiles%\Apache NetBeans\jdk\bin\javac.exe" (
    where javac.exe >nul 2>nul || set "JAVA_HOME=%ProgramFiles%\Apache NetBeans\jdk"
)
if not defined MVN_CMD (
    echo Maven 3.9 or newer was not found. Install Maven or add it to PATH.
    goto failed
)

if /i "%~1"=="test" (
    call "%MVN_CMD%" test
    if errorlevel 1 goto failed
    goto finished
)

call "%MVN_CMD%" -DskipTests package
if errorlevel 1 goto failed
copy /Y "target\haplo-earth-1.0-SNAPSHOT.jar" "release\HaploEarth\HaploEarth.jar" >nul
if errorlevel 1 goto failed
echo Build ready: release\HaploEarth\Start.cmd

:finished
popd
exit /b 0

:failed
popd
exit /b 1
