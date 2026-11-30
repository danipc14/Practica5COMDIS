@echo off
rem arranca el servidor del chat
cd /d "%~dp0" && mvnw.cmd -q compile exec:exec@servidor
