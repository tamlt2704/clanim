@echo off
rem Start shadow-cljs watch + dev server (http://localhost:8080) + nREPL.
rem WINDOWS-ROOT makes Java use the Windows certificate store (needed behind an HTTPS proxy).
cd /d %~dp0
set JAVA_TOOL_OPTIONS=-Djavax.net.ssl.trustStoreType=WINDOWS-ROOT
java -jar .tools\deps.jar -M:dev -m shadow.cljs.devtools.cli %*
