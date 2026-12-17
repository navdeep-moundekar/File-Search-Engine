@echo off
setlocal
pushd "%~dp0"
if not exist build\classes mkdir build\classes
if not exist dist mkdir dist
javac --release 17 -encoding UTF-8 -d build\classes src\main\java\filesearch\Main.java src\main\java\filesearch\SearchEngine.java src\main\java\filesearch\Tokenizer.java src\main\java\filesearch\Trie.java
if errorlevel 1 goto fail
jar --create --file dist\file-search-engine.jar --main-class filesearch.Main -C build\classes .
if errorlevel 1 goto fail
echo Build successful: dist\file-search-engine.jar
popd
exit /b 0
:fail
popd
exit /b 1
