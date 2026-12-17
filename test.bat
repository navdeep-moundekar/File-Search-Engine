@echo off
setlocal
pushd "%~dp0"
call build.bat
if errorlevel 1 (popd & exit /b 1)
if not exist build\test-classes mkdir build\test-classes
javac --release 17 -encoding UTF-8 -cp build\classes -d build\test-classes src\test\java\filesearch\SearchEngineTest.java
if errorlevel 1 (popd & exit /b 1)
java -cp "build\classes;build\test-classes" filesearch.SearchEngineTest
set "RESULT=%ERRORLEVEL%"
popd
exit /b %RESULT%
