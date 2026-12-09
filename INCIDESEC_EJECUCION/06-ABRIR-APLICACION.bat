@echo off
rem Abre la aplicacion local; Thunderbird solo si existe. Los buzones usan IMAP 127.0.0.1:1143 (Victus) y 127.0.0.1:1144 (Mayecy).
start "" "http://localhost:5173"
if exist "%LOCALAPPDATA%\Mozilla Thunderbird\thunderbird.exe" start "" "%LOCALAPPDATA%\Mozilla Thunderbird\thunderbird.exe"
exit /b 0
