# 기여 안내

## 가장 도움이 되는 기여: 미해결 변환 채우기

`data/v1/unresolved-succession.tsv`는 행정구역 개편 때 자동으로 후계 코드를 찾지 못한 말소 코드 목록입니다. 동 통폐합·명칭 변경·구 신설처럼 이름이 바뀐 경우가 대부분이고, 사람이 행안부 변경내역을 보고 채워야 합니다.

1. `unresolved-succession.tsv`에서 코드와 말소일(`abolished_on`)을 확인합니다.
2. [행안부 주민등록 게시판](https://www.mois.go.kr/frt/bbs/type001/commonSelectBoardList.do?bbsId=BBSMSTR_000000000052)에서 그 시행일의 게시글을 찾아, 첨부된 변경내역 문서에서 변경 전·후를 확인합니다.
3. [`overrides/successions.tsv`](overrides/successions.tsv)에 한 줄을 추가합니다.

   | 열 | 값 |
   |---|---|
   | `from_code` | 말소된 옛 코드 |
   | `to_code` | 새 코드. 후계가 없음을 확인했으면 비워 둡니다 |
   | `effective_date` | 옛 코드의 말소일과 같아야 합니다 |
   | `note` | 근거 (게시글 제목 등) |

   - 하나가 여러 개로 나뉘었으면 같은 `from_code`로 여러 줄을 넣습니다.
   - 시군구가 다른 시도로 옮겼다면 시군구 한 줄만 넣어도 그 아래 읍면동은 자동으로 이어집니다.
   - 통합·분동·흡수·출장소 폐지·구 개편처럼 유형별로 넣는 법과 근거 문서 찾는 법은 [운영 매뉴얼](docs/operations.md#3-변환-채우기고치기-overrides)에 있습니다.
4. `overrides/successions.tsv`를 PR로 올립니다. PR에 근거 게시글 주소를 적어 주세요. CI("overrides 검증")가 행안부 원천으로 파이프라인을 돌려, 원천과 맞지 않으면(없는 코드, 말소일과 다른 날짜) 실패합니다.
5. 머지되면 수집 워크플로가 바로 데이터를 다시 만들어 배포합니다. 머지 전에 로컬에서 보고 싶으면 아래를 돌립니다. 해당 코드가 `unresolved-succession.tsv`에서 빠지고 `succession.tsv`에 `MANUAL`로 들어가야 합니다.

   ```bash
   ./gradlew :pipeline:run --args="build --from-mois"
   ```

## 데이터 오류 제보

코드·이름·유효기간·변환이 원천과 다르면 "데이터 오류" 이슈로 알려 주세요. 근거(행안부 게시글 주소 등)가 있으면 빨리 고칠 수 있습니다.

## 코드 기여

- JDK 17이 필요합니다. `./gradlew build`가 통과해야 합니다(테스트, 라인 커버리지 80%, 컴파일 경고 0).
- 새 동작에는 테스트를 함께 넣어 주세요.
- 테스트에 행안부 원천 파일이나 페이지를 그대로 넣지 마세요. 이용 조건이 확인되지 않았으므로 합성 데이터를 씁니다.
- `v1` 데이터의 파일·열 구성은 바꾸지 않습니다. 형식 변경은 `v2`로 따로 엽니다.
- 커밋 메시지는 `feat:`, `fix:`, `docs:`, `data:`, `ci:`, `test:`, `refactor:`, `chore:`로 시작합니다.
- PR은 작게, 한 가지 목적으로 나눠 주세요.

## 보안 문제

공개 이슈 대신 [SECURITY.md](SECURITY.md)의 방법으로 알려 주세요.
