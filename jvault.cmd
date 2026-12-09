@echo off
set JAR_PATH=%~dp0target\jvault.jar
if not exist "%JAR_PATH%" (
    echo Building jvault.jar...
    call "%~dp0mvnw.cmd" -f "%~dp0pom.xml" clean package -DskipTests
)
java -jar "%JAR_PATH%" %*