@echo off
rem Build a static site in dist\ : docs at dist\index.html, app at dist\app\.
rem Host dist\ on any static web server (GitHub Pages, S3, nginx, IIS).
cd /d %~dp0
call shadow.cmd release site || exit /b 1
copy /y public\*.html dist\app\ >nul
xcopy /e /i /y /q public\textures dist\app\textures >nul
if exist public\voice xcopy /e /i /y /q public\voice dist\app\voice >nul
copy /y docs\*.html dist\ >nul
if exist docs\media xcopy /e /i /y /q docs\media dist\media >nul
echo Built dist\  (serve it, e.g. python -m http.server -d dist 8000)
