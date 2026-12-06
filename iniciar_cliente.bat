@echo off
title Restaurante 2026 - Cliente Swing
cd /d "%~dp0"

set "JAR_CLIENTE=RestauranteCliente.jar"
if not exist "%JAR_CLIENTE%" (
    if exist "dist\RestauranteCliente.jar" set "JAR_CLIENTE=dist\RestauranteCliente.jar"
)
if not exist "%JAR_CLIENTE%" (
    if exist "Restaurante.jar" set "JAR_CLIENTE=Restaurante.jar"
)
if not exist "%JAR_CLIENTE%" (
    echo [ERROR] No se encontro RestauranteCliente.jar.
    pause
    exit /b 1
)

if "%RESTAURANTE_API_URL%"=="" set "RESTAURANTE_API_URL=http://127.0.0.1:8080"
echo Iniciando Cliente Swing conectado a %RESTAURANTE_API_URL%...
java -jar "%JAR_CLIENTE%"
