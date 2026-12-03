# kr-admin-codes

[![CI](https://github.com/now-start/kr-admin-codes/actions/workflows/ci.yml/badge.svg)](https://github.com/now-start/kr-admin-codes/actions/workflows/ci.yml)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.now-start/kr-admin-codes-sdk)](https://central.sonatype.com/artifact/io.github.now-start/kr-admin-codes-sdk)

대한민국 **행정동·법정동 코드**와 **변경 이력**을 매일 자동으로 정리해 공개하는 데이터셋과 Java SDK입니다.

- 행정안전부가 배포하는 원천 파일을 가공합니다 (1984년부터의 전체 이력 포함).
- 행정구역 개편으로 바뀐 **옛 코드 → 새 코드 변환표**를 함께 제공합니다.
- Java SDK는 데이터를 jar에 내장하고, 실행 중에 스스로 최신 데이터로 갱신합니다.

> 정부와 무관한 개인 프로젝트입니다. SLA가 없습니다. 운영 환경에서는 SDK 내장 스냅샷을 쓰거나 데이터를 직접 미러링하세요.

## 쓰는 방법

### Java SDK

아래 예시는 첫 릴리스 버전입니다. 최신 버전은 위 Maven Central 배지를 보세요. 변경 내용은 [Releases](https://github.com/now-start/kr-admin-codes/releases)에 있습니다.

```kotlin
dependencies {
    implementation("io.github.now-start:kr-admin-codes-sdk:0.1.0")
}
```

```xml
<dependency>
    <groupId>io.github.now-start</groupId>
    <artifactId>kr-admin-codes-sdk</artifactId>
    <version>0.1.0</version>
</dependency>
```

Java 17 이상, 외부 라이브러리 의존성 없음.

```java
try (AdminCodes codes = AdminCodes.builder().build()) {
    codes.adminDong("1111051500");                           // 코드로 찾기 (말소된 코드 포함)
    codes.convert("4211052000");                             // 오늘 기준 코드로: 강원도 춘천시 교동 → 강원특별자치도 춘천시 교동
    codes.convert("4211052000", LocalDate.of(2023, 6, 10));  // 그날 기준 (그날은 옛 코드가 유효해서 자기 자신)
    codes.adminDongs();                                      // 오늘 유효한 행정동 전체
    codes.legalDongsOf("1111051500");                        // 그 행정동이 관할하는 법정동
    codes.adminDongsOf("1111010100");                        // 그 법정동을 관할하는 행정동
}
```

`AdminCodes`는 내부에 스냅샷과 갱신 스레드를 들고 있으므로 앱에 하나만 만들어 씁니다.

```java
@Bean(destroyMethod = "close")
AdminCodes adminCodes() {
    return AdminCodes.builder().build();
}
```

### 파일 직접 사용 (언어 무관)

| 주소 | |
|---|---|
| `https://now-start.github.io/kr-admin-codes/v1/<파일>` | GitHub Pages (기본) |
| `https://cdn.jsdelivr.net/gh/now-start/kr-admin-codes@main/data/v1/<파일>` | jsDelivr 미러 (캐시로 반영이 늦을 수 있음) |

```python
import pandas as pd

admin = pd.read_csv("https://now-start.github.io/kr-admin-codes/v1/admin-dong.tsv",
                    sep="\t", dtype=str, keep_default_na=False)
```

코드는 반드시 문자열로 읽으세요. `meta.tsv`의 `version`이 같으면 데이터도 같습니다.

## 데이터

UTF-8, 탭 구분, 첫 줄 헤더. 날짜는 `YYYY-MM-DD`이고 비어 있으면 값이 없다는 뜻입니다.

| 파일 | 내용 | 열 |
|---|---|---|
| `admin-dong.tsv` | 행정동(행정기관) | code, sido, sigungu, dong, valid_from, valid_to |
| `legal-dong.tsv` | 법정동 | code, sido, sigungu, eupmyeondong, ri, valid_from, valid_to |
| `admin-legal-link.tsv` | 행정동 ↔ 법정동 | admin_code, legal_code, valid_from, valid_to |
| `succession.tsv` | 옛 코드 → 새 코드 | from_code, to_code, effective_date, method |
| `unresolved-succession.tsv` | 자동으로 잇지 못한 말소 코드 (2023년 이후) | code, sido, sigungu, dong, abolished_on |
| `meta.tsv` | 형식, 기준일, 버전, 파일별 sha256 | key, value |
| `source.tsv` | 원천 게시글, zip 해시 | key, value |

- **유효기간**은 `[valid_from, valid_to)`입니다. `valid_from` 당일부터 `valid_to` 전날까지 유효하고, `valid_to`가 비어 있으면 지금도 유효합니다. 원천에는 생성일과 말소일이 같은 행도 있는데, 그대로 두되 어떤 날짜에도 유효하지 않은 것으로 봅니다.
- **코드**는 10자리(시도 2 + 시군구 3 + 읍면동 3 + 리 2)입니다. 뒤쪽이 0으로 채워진 정도로 단위를 판별합니다.
- **변환**의 `method`: `NAME_MATCH`는 같은 날 생긴 같은 이름·같은 상위 단위의 코드로 자동 연결(구 자체가 바뀌면 새 구 아래 같은 이름의 동), `MANUAL`은 [`overrides/successions.tsv`](overrides/successions.tsv)에서 사람이 입력한 것입니다. 1:N으로 나뉘면 여러 행입니다. `method`에는 나중에 새 값이 추가될 수 있으니 모르는 값도 받아들이게 읽으세요(SDK는 모르는 값을 `OTHER`로 읽습니다).
- **출장소**는 원천 그대로 포함합니다. 매핑에는 출장소가 자기 코드를 법정동 코드 자리에 넣은 행이 있습니다(법정동 파일에는 없는 코드).
- `v1`의 파일·열 구성은 바꾸지 않습니다. 형식이 바뀌면 `v2`를 새로 엽니다.

## 동작 방식

1. 매일 두 번(03:23, 15:23 KST) GitHub Actions가 행안부 게시판에서 최신 `jscode(말소코드포함).zip`을 받아 `data/v1`을 다시 만듭니다. `overrides`나 파이프라인 코드가 main에 머지될 때도 바로 다시 만듭니다. 검증(알려진 개편 사례, 코드·변환 소실 등)에 실패하면 아무것도 쓰지 않고 이슈를 남깁니다.
2. 데이터가 바뀌면 PR을 만들고, 빌드·테스트를 통과하면 자동으로 main에 머지합니다. 유효 행정동 수가 10% 넘게 바뀌는 등 변화가 크면 머지하지 않고 PR만 열어 두며, 사람이 확인한 뒤 머지합니다. 자동으로 잇지 못한 변환이 새로 생기면 이슈를 남깁니다. 사람이 개입하는 방법은 [운영 매뉴얼](docs/operations.md)에 있습니다.
3. main의 `data/v1`이 GitHub Pages에 배포되고, jsDelivr도 같은 파일을 서빙합니다.
4. SDK는 jar에 든 스냅샷으로 시작해 1분 뒤, 그 후 6시간마다 `meta.tsv`를 확인합니다. 버전이 바뀌었으면 파일을 받아 sha256과 기준일을 확인한 뒤 통째로 바꿉니다. 실패하면 가진 데이터를 계속 씁니다.

행안부 게시 → 12시간 안에 수집·자동 머지(GitHub 예약 실행이라 몇 시간 늦어질 수 있음) → 몇 분 안에 Pages → 실행 중인 SDK는 그로부터 최대 6시간 안에 반영됩니다.

## SDK 설정

| 설정 | 기본값 | 설명 |
|---|---|---|
| `autoRefresh(boolean)` | `true` | `false`면 스스로 통신하지 않고 내장 데이터를 씀(`refreshNow()`를 부를 때만 통신) |
| `refreshInterval(Duration)` | 6시간 | 원격 확인 주기. 1분보다 짧으면 거부 |
| `sources(List<URI>)` | Pages, jsDelivr | 순서대로 시도. 사내 미러로 바꿀 수 있음(http·https, 호스트가 있고 쿼리 없는 디렉터리 주소) |
| `clock(Clock)` | 시스템 시계 | 현재 시각. 날짜 없는 조회의 "오늘"은 시계의 시간대와 관계없이 한국 날짜 |

- `refreshNow()`: 지금 원격을 확인합니다. 예외를 던지지 않고, 최대 약 3분 걸릴 수 있습니다.
- `info()`: 쓰고 있는 스냅샷의 버전·기준일·출처·마지막 확인 시각입니다. 헬스 체크에 쓰세요.
- 기본 설정에서는 `now-start.github.io`와 `cdn.jsdelivr.net`에 접속합니다.
- 데이터 변경은 SDK 버전을 올리지 않아도 반영됩니다. SDK 코드 변경이나 `autoRefresh(false)` 환경은 새 버전이 필요합니다.
- 원격 스냅샷은 파일별 sha256과 `version`이 `meta.tsv`와 맞을 때만 받습니다. 이것은 전송 중 손상을 막는 무결성 검사이고 서명이 아니므로, 사내 미러는 https로 두세요.
- 지금 가진 것보다 기준일이 이르거나, 오늘보다 31일 넘게 미래인 원격 스냅샷은 받지 않습니다. 응답은 meta 64KB, 데이터 파일 32MB까지만 받습니다.
- `AdminCodes`는 갱신 스레드를 가지므로 다 쓰면 `close()`하세요. 닫지 않으면 스레드와 스냅샷이 남습니다(데몬 스레드라 JVM 종료는 막지 않음).

## 한계

- 2023년 이후 개편은 행안부 변경내역 문서를 근거로 모두 이어 두었습니다. 새 개편에서 자동으로 잇지 못한 변환은 `unresolved-succession.tsv`에 남고 이슈가 열리며, 채워지기 전까지 그 코드의 `convert`는 빈 목록을 돌려줍니다. 채우는 방법은 [운영 매뉴얼](docs/operations.md#3-변환-채우기고치기-overrides)에 있습니다.
- 동이 나뉘거나 광역동이 다시 나뉜 경우(예: 2024년 부천시 일반구 신설) 변환은 관할 법정동을 기준으로 한 후보 목록이라, 실제로는 그중 일부 동에만 해당할 수 있습니다.
- 2023년 이전 데이터는 원천 그대로이며 정확도를 따로 검증하지 않았습니다.
- 법정동 코드의 옛 → 새 변환은 없습니다(원천의 변환 근거가 행정동만 있음).
- 행안부가 시행일 뒤에 게시하는 변경은 게시된 뒤에 반영됩니다.

## 라이선스와 출처

- 소스 코드: MIT ([LICENSE](LICENSE))
- 데이터(`data/`): 행정안전부 「행정기관(행정동) 및 관할구역(법정동) 변경내역」 첨부 자료를 가공한 것으로, MIT 라이선스가 적용되지 않습니다. 자세한 내용은 [NOTICE](NOTICE)를 보세요. 데이터를 쓸 때는 "출처: 행정안전부"를 표시해 주세요.

## 개발

JDK 17이 필요합니다(Gradle toolchain이 찾거나 내려받습니다).

```bash
./gradlew build                                          # 빌드·테스트·커버리지(80%) 검사
./gradlew :pipeline:run --args="check-source"            # 최신 원천 게시글 확인 (zip은 받지 않음)
./gradlew :pipeline:run --args="build --from-mois"       # 원천을 받아 data/v1 생성
```

| 모듈 | 내용 |
|---|---|
| `model` | 공통 record (Java 17) |
| `pipeline` | 수집·파싱·변환표 도출·검증·TSV 쓰기 CLI (Java 17) |
| `sdk` | 조회 SDK (Java 17, 외부 의존성 없음) |

기여 방법은 [CONTRIBUTING.md](CONTRIBUTING.md), 보안 제보는 [SECURITY.md](SECURITY.md)를 보세요.
