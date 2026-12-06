@echo off
title Restaurante 2026 - Backend API
cd /d "%~dp0"

set "JAR_BACKEND=RestauranteBackend.jar"
if not exist "%JAR_BACKEND%" (
    if exist "dist\RestauranteBackend.jar" set "JAR_BACKEND=dist\RestauranteBackend.jar"
)
if not exist "%JAR_BACKEND%" (
    echo [ERROR] No se encontro RestauranteBackend.jar.
    pause
    exit /b 1
)

if "%API_HOST%"=="" set "API_HOST=0.0.0.0"
if "%API_PORT%"=="" set "API_PORT=8080"
echo Iniciando Backend REST en %API_HOST%:%API_PORT%...
java -jar "%JAR_BACKEND%"
