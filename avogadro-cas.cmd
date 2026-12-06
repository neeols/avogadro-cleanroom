@echo off
setlocal
if not exist "%~dp0build\cas\java.args" call "%~dp0gradlew.bat" -p "%~dp0." installCas --quiet
if errorlevel 1 exit /b 1
set /p CAS_JAVA=<"%~dp0build\cas\java-path.txt"
"%CAS_JAVA%" @"%~dp0build\cas\java.args" io.github.wurtzitane.avogadro.cas.CasCli %*
