@echo off
rem Impact Shake: installs the camera patch (Java agent) into Project Zomboid.
rem Double-click this file. Details: install.ps1 and the README on GitHub.
echo Installing the Impact Shake camera patch...
echo.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0install.ps1" %*
echo.
if errorlevel 1 (echo Something went wrong, see the message above.) else (echo Done. Start Project Zomboid through Steam as usual.)
pause
