@echo off
setlocal
set "JAMES_JAVA=java.exe"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\javac.exe" set "JAMES_JAVA=%JAVA_HOME%\bin\java.exe"
"%JAMES_JAVA%" -Xmx1024m -Dfile.encoding=UTF-8 -jar "%~dp0lib\james.jar" %*
exit /b %errorlevel%
