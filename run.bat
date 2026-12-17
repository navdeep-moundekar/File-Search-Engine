@echo off
setlocal
pushd "%~dp0"
if not exist dist\file-search-engine.jar call build.bat
if errorlevel 1 (popd & exit /b 1)
java -jar dist\file-search-engine.jar %*
set "RESULT=%ERRORLEVEL%"
popd
exit /b %RESULT%
