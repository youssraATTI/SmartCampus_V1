$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')
docker run --rm --mount "type=bind,source=$($PWD.Path),target=/source,readonly" -v smartcampus-test-m2:/root/.m2 maven:3.9-eclipse-temurin-17 sh -ec 'mkdir /build && cd /build && cp -r /source/pom.xml /source/frontend /source/src . && mvn -B clean verify'
if ($LASTEXITCODE -ne 0) { throw 'Echec des tests Maven. Voir le premier message ERROR.' }
