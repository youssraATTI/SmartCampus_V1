@echo off
title SmartCampus - Contact (bon dossier)
cd /d "%~dp0"
echo.
echo Dossier servi : %CD%
echo.
findstr /C:"contact-v9" contact.html >nul || (echo ERREUR version contact.html & pause & exit /b 1)
findstr /C:"Appeler" contact.html >nul && (echo ERREUR ancienne page & pause & exit /b 1)
echo OK contact-v9
set PORT=5501
echo %PORT%> .local-front-port
where node >nul 2>&1 || (echo Installez Node.js & pause & exit /b 1)
start "" cmd /c "timeout /t 3 /nobreak >nul & start http://127.0.0.1:5501/contact.html?v=9"
npx --yes http-server . -p 5501 -a 127.0.0.1 -c-1