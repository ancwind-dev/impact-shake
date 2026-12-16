@echo off
rem Impact Shake: removes the camera patch (Java agent) from Project Zomboid.
echo Removing the Impact Shake camera patch...
echo.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0install.ps1" -Uninstall %*
echo.
if errorlevel 1 (echo Something went wrong, see the message above.) else (echo Done. The game is back to normal.)
pause
