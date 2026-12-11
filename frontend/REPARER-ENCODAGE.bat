@echo off
title SmartCampus - Reparer encodage UTF-8
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0reparer-encodage.ps1"
echo.
echo Fichiers HTML/JS/CSS repares en UTF-8. Relancez DEMARRER-SITE.bat
pause