# Core 시험 재현

2026-11-29 최종 Core 시험에서 사용한 환경과 명령이다.

| 항목 | 값 |
| --- | --- |
| 실행 셸 | Windows PowerShell에서 `wsl -d Ubuntu-24.04 -- docker run …`을 호출했다. Gradle은 WSL의 Docker 컨테이너 안에서 Linux `sh`로 실행했다. |
| Gradle·JDK | 이미지 `gradle:8.14.3-jdk21`. Temurin 21.0.9+10 LTS, 컨테이너의 `JAVA_HOME=/opt/java/openjdk`, Java 실행 파일 `/opt/java/openjdk/bin/java`. Windows의 `JAVA_HOME`은 사용하지 않는다. |
| Docker·DB | WSL Ubuntu-24.04의 Docker 데몬을 사용했다. 시험이 시작되면 Testcontainers가 `pgvector/pgvector:0.8.1-pg16`을 임시로 띄우고 임의의 호스트 포트를 사용한다. |
| 저장소 | Windows `C:\workspace\enterprise-knowledge-loop`, WSL `/mnt/c/workspace/enterprise-knowledge-loop`, 빌드 컨테이너 `/src`. |

## 실행 전

1. PowerShell에서 `wsl -d Ubuntu-24.04 -- docker info`를 실행해 Docker 데몬 연결을 확인한다. 데몬이 꺼져 있으면 WSL에서 `sudo systemctl start docker`로 시작한다. systemd를 쓰지 않는 배포판에서는 `sudo service docker start`를 사용한다.
2. 저장소에 `db/migration/`의 V1~V21, `db/smoke_test*.sql`, `infra/db/init-ekl.sh`가 있어야 한다. 기본 마이그레이션과 SQL 스모크 시험은 Git에서 제외된 로컬 파일이다. V22~V27은 `core/src/main/resources/db/migration/`에 있다.
3. 최초 실행에는 필요한 Docker 이미지를 받을 수 있어야 한다. Gradle 캐시 볼륨 `ekl-core-gradle-cache`가 비어 있으면 아래 명령의 `--offline`을 한 번 빼고 실행해 의존성을 받아 둔다.

시험은 PostgreSQL 초기화 스크립트와 시험용 접속 설정을 자체적으로 사용한다. 개발용 Docker Compose와 별도 DB 접속 설정은 필요 없다. [DB 컨테이너 설정](core/src/test/java/com/ekl/core/CoreBootstrapTest.java)

## 실제로 실행한 명령

Windows PowerShell에서 실행한다. 저장소 위치가 다르면 마지막 줄의 `/mnt/c/workspace/enterprise-knowledge-loop`를 실제 WSL 경로로 바꾼다. 소스와 DB 시험 자료는 컨테이너의 `/tmp/ekl-check`에 복사한다.

```powershell
$run=@'
set -eu
mkdir -p /tmp/ekl-check/core /tmp/ekl-check/db /tmp/ekl-check/infra/db
cp -r /src/core/src /src/core/gradle /src/core/gradlew /src/core/*.gradle.kts /tmp/ekl-check/core/
cp -r /src/db/migration /src/db/smoke_test*.sql /tmp/ekl-check/db/
cp /src/infra/db/init-ekl.sh /tmp/ekl-check/infra/db/
cd /tmp/ekl-check/core
mkdir -p /src/core/build/case-check
if sh ./gradlew --offline test bootJar --console=plain > /tmp/core-check.log 2>&1; then code=0; else code=$?; fi
if [ -d build/test-results/test ]; then cp build/test-results/test/TEST-*.xml /src/core/build/case-check/; fi
cat /tmp/core-check.log
exit $code
'@
$run = $run.Replace("`r`n","`n")
wsl -d Ubuntu-24.04 -- docker run --rm --network host -e TESTCONTAINERS_HOST_OVERRIDE=127.0.0.1 -v /var/run/docker.sock:/var/run/docker.sock -v ekl-core-gradle-cache:/home/gradle/.gradle -v /mnt/c/workspace/enterprise-knowledge-loop:/src gradle:8.14.3-jdk21 sh -c $run
```

## 결과 확인

2026-11-29 실행에서 `BUILD SUCCESSFUL`을 확인했다. PostgreSQL 통합 시험 7개와 Java AI HTTP 계약 시험 1개가 통과했다. XML 보고서는 Windows 저장소의 `core/build/case-check/`에 복사된다. `bootJar` 산출물은 빌드 컨테이너 안에 생성되며, 이 명령은 XML 보고서만 저장소에 복사한다.
