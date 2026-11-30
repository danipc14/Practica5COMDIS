@echo off
rem arranca un cliente del chat
cd /d "%~dp0" && mvnw.cmd -q compile exec:exec@cliente
