package org.nowstart.kradmincodes.pipeline.validate;

import static java.util.stream.Collectors.toSet;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.nowstart.kradmincodes.model.AdminDong;
import org.nowstart.kradmincodes.model.AdminLegalLink;
import org.nowstart.kradmincodes.model.LegalDong;
import org.nowstart.kradmincodes.model.Validity;
import org.nowstart.kradmincodes.pipeline.Dataset;
import org.nowstart.kradmincodes.pipeline.validate.KnownCases.ExpectedSuccession;
import org.nowstart.kradmincodes.pipeline.validate.KnownCases.ExpectedValidity;

/**
 * 쓰기 전에 데이터를 검사한다. 오류는 원천이 깨졌거나 파싱이 틀렸다는 신호라 쓰지 않고 멈춘다. 경고는 데이터에 원래 있는 품질 문제라
 * 기록만 한다. 검토 항목은 원천이 맞더라도 변화가 커서 사람이 확인할 것이라, 갱신 PR을 자동으로 머지하지 않게 한다.
 */
public final class DatasetValidator {

    /** 정확도를 보장하는 범위의 시작. 이전 데이터의 품질 문제는 경고로만 남긴다. */
    public static final LocalDate GUARANTEED_FROM = LocalDate.of(2023, 1, 1);

    /** 유효 행정동 수가 이 비율보다 크게 바뀌면 사람이 확인한다. */
    static final double ACTIVE_CHANGE_REVIEW_RATIO = 0.10;

    private static final int EXAMPLE_LIMIT = 5;
    private static final String PAIR_SEPARATOR = "→";

    private final LocalDate guaranteedFrom;
    private final KnownCases knownCases;

    public DatasetValidator(LocalDate guaranteedFrom, KnownCases knownCases) {
        this.guaranteedFrom = Objects.requireNonNull(guaranteedFrom, "guaranteedFrom");
        this.knownCases = Objects.requireNonNull(knownCases, "knownCases");
    }

    /** 이전 데이터가 없을 때(첫 생성). */
    public ValidationReport validate(Dataset current) {
        var issues = new Issues();
        checkBaseline(current, issues);
        return issues.toReport();
    }

    /** 이전 데이터와 비교까지 한다. {@code asOf}는 유효 행정동 수를 세는 기준일이다. */
    public ValidationReport validate(Dataset current, Dataset previous, LocalDate asOf) {
        return validate(current, previous, asOf, Set.of());
    }

    /**
     * {@code overriddenCodes}는 overrides에 있는 옛 코드다. 사람이 정답을 넣은 코드라 이전 변환이 바뀌거나 사라져도 의도한
     * 정정으로 본다(틀린 자동 연결을 overrides로 고치는 경우).
     */
    public ValidationReport validate(
            Dataset current, Dataset previous, LocalDate asOf, Set<String> overriddenCodes) {
        var issues = new Issues();
        checkBaseline(current, issues);
        checkAgainstPrevious(current, previous, asOf, Set.copyOf(overriddenCodes), issues);
        return issues.toReport();
    }

    private void checkBaseline(Dataset current, Issues issues) {
        checkUnique("행정동", current.adminDongs(), AdminDong::code, issues);
        checkUnique("법정동", current.legalDongs(), LegalDong::code, issues);
        checkLinks(current, issues);
        checkEmptyValidity(current, issues);
        checkKnownCases(current, issues);
        if (!current.unresolved().isEmpty()) {
            issues.warnings.add("자동으로 잇지 못한 말소 행정동 " + current.unresolved().size() + "건 (" + guaranteedFrom
                    + " 이후): unresolved-succession.tsv를 보고 overrides/successions.tsv에 채우세요");
        }
    }

    private static <T> void checkUnique(String label, List<T> rows, Function<T, String> code, Issues issues) {
        Set<String> seen = new HashSet<>();
        List<String> duplicates = rows.stream().map(code).filter(c -> !seen.add(c)).toList();
        if (!duplicates.isEmpty()) {
            issues.errors.add(label + " 코드가 중복됩니다 " + duplicates.size() + "건, 예: " + examples(duplicates));
        }
    }

    private void checkLinks(Dataset current, Issues issues) {
        Set<String> adminCodes = current.adminDongs().stream().map(AdminDong::code).collect(toSet());
        Set<String> legalCodes = current.legalDongs().stream().map(LegalDong::code).collect(toSet());
        List<String> recent = new ArrayList<>();
        int old = 0;
        int officeSelfLinks = 0;
        for (AdminLegalLink link : current.links()) {
            if (adminCodes.contains(link.adminCode()) && legalCodes.contains(link.legalCode())) {
                continue;
            }
            if (isOfficeSelfLink(link, adminCodes)) {
                officeSelfLinks++;
            } else if (link.validity().isValidOnOrAfter(guaranteedFrom)) {
                recent.add(link.adminCode() + "→" + link.legalCode());
            } else {
                old++;
            }
        }
        if (!recent.isEmpty()) {
            issues.errors.add("매핑이 원천에 없는 코드를 가리킵니다 (" + guaranteedFrom + " 이후 유효) " + recent.size()
                    + "건, 예: " + examples(recent));
        }
        if (officeSelfLinks > 0) {
            issues.warnings.add("출장소처럼 자기 코드를 법정동 코드로 가리키는데 법정동 파일에 없는 매핑 " + officeSelfLinks
                    + "건 (원천 특성)");
        }
        if (old > 0) {
            issues.warnings.add(guaranteedFrom + " 이전에 끝난 매핑 중 원천에 없는 코드를 가리키는 것 " + old + "건");
        }
    }

    /**
     * 출장소는 법정 구역이 아니라서 원천 매핑이 행정동 코드를 그대로 법정동 코드 자리에 넣는다. 그 코드는 법정동 파일에 없다
     * (2026-11-11 원천 기준 12건 중 9건이 2023년 이후 유효).
     */
    private static boolean isOfficeSelfLink(AdminLegalLink link, Set<String> adminCodes) {
        return link.adminCode().equals(link.legalCode()) && adminCodes.contains(link.adminCode());
    }

    private static void checkEmptyValidity(Dataset current, Issues issues) {
        long admin = countEmpty(current.adminDongs(), AdminDong::validity);
        long legal = countEmpty(current.legalDongs(), LegalDong::validity);
        long link = countEmpty(current.links(), AdminLegalLink::validity);
        if (admin + legal + link > 0) {
            issues.warnings.add("유효기간이 비어 있는 행(생성일자 ≥ 말소일자): 행정동 " + admin + ", 법정동 " + legal
                    + ", 매핑 " + link + " — 어떤 날짜에도 유효하지 않은 것으로 취급합니다");
        }
    }

    private void checkKnownCases(Dataset current, Issues issues) {
        Map<String, AdminDong> byCode = current.adminDongs().stream()
                .collect(Collectors.toMap(AdminDong::code, Function.identity(), (a, b) -> a));
        for (ExpectedValidity expected : knownCases.codes()) {
            AdminDong row = byCode.get(expected.code());
            Validity want = new Validity(expected.from(), expected.toExclusive());
            if (row == null || !row.validity().equals(want)) {
                issues.errors.add("알려진 사례와 다릅니다: " + expected.code() + " 기대 " + want + ", 실제 "
                        + (row == null ? "없음" : row.validity()));
            }
        }
        Set<String> pairs = pairsOf(current);
        for (ExpectedSuccession expected : knownCases.successions()) {
            String pair = expected.fromCode() + "→" + expected.toCode();
            if (!pairs.contains(pair)) {
                issues.errors.add("알려진 변환이 없습니다: " + pair);
            }
        }
    }

    private static void checkAgainstPrevious(
            Dataset current, Dataset previous, LocalDate asOf, Set<String> overriddenCodes, Issues issues) {
        checkNoCodeLost("행정동", previous.adminDongs(), current.adminDongs(), AdminDong::code, issues);
        checkNoCodeLost("법정동", previous.legalDongs(), current.legalDongs(), LegalDong::code, issues);
        if (current.links().size() < previous.links().size()) {
            issues.errors.add("매핑 행 수가 줄었습니다: " + previous.links().size() + " → " + current.links().size());
        }
        checkNoSuccessionLost(current, previous, overriddenCodes, issues);
        checkSettledRowsUnchanged(current, previous, issues);
        long before = countActive(previous.adminDongs(), asOf);
        long after = countActive(current.adminDongs(), asOf);
        if (before > 0 && Math.abs(after - before) > before * ACTIVE_CHANGE_REVIEW_RATIO) {
            issues.reviews.add(asOf + " 기준 유효 행정동 수가 크게 바뀌었습니다: " + before + " → " + after);
        }
    }

    private static <T> void checkNoCodeLost(
            String label, List<T> previous, List<T> current, Function<T, String> code, Issues issues) {
        Set<String> currentCodes = current.stream().map(code).collect(toSet());
        List<String> lost = previous.stream().map(code).filter(c -> !currentCodes.contains(c)).sorted().toList();
        if (!lost.isEmpty()) {
            issues.errors.add("이전 데이터에 있던 " + label + " 코드가 사라졌습니다 " + lost.size() + "건, 예: "
                    + examples(lost));
        }
    }

    /**
     * overrides 줄이 지워지거나 파이프라인 규칙이 바뀌어 변환이 사라지는 일을 막는다. overrides에 있는 코드는 사람이 정한 대로
     * 바뀐 것이라 뺀다. 그 밖의 의도한 정정이면 data/v1/succession.tsv에서 이전 줄을 먼저 지운다.
     */
    private static void checkNoSuccessionLost(
            Dataset current, Dataset previous, Set<String> overriddenCodes, Issues issues) {
        Set<String> currentPairs = pairsOf(current);
        List<String> lost = pairsOf(previous).stream()
                .filter(pair -> !currentPairs.contains(pair))
                .filter(pair -> !overriddenCodes.contains(pair.substring(0, pair.indexOf(PAIR_SEPARATOR))))
                .sorted()
                .toList();
        if (!lost.isEmpty()) {
            issues.errors.add("이전 데이터에 있던 변환이 사라졌습니다 " + lost.size() + "건, 예: " + examples(lost)
                    + " (의도한 정정이면 data/v1/succession.tsv에서 해당 줄을 먼저 지우세요)");
        }
    }

    private static Set<String> pairsOf(Dataset dataset) {
        return dataset.successions().stream().map(s -> s.fromCode() + PAIR_SEPARATOR + s.toCode()).collect(toSet());
    }

    /**
     * 이미 확정된 값(시작일, 끝난 유효기간, 이름)이 바뀐 행은 원천 정정이거나 파싱 오류일 수 있어 사람이 본다. 열려 있던 행이
     * 새로 말소되는 것은 평소 일이라 뺀다.
     */
    private static void checkSettledRowsUnchanged(Dataset current, Dataset previous, Issues issues) {
        List<String> changed = new ArrayList<>(changedSettledRows(previous.adminDongs(), current.adminDongs(),
                AdminDong::code, AdminDong::validity, a -> List.of(a.sido(), a.sigungu(), a.dong())));
        changed.addAll(changedSettledRows(previous.legalDongs(), current.legalDongs(), LegalDong::code,
                LegalDong::validity, l -> List.of(l.sido(), l.sigungu(), l.eupmyeondong(), l.ri())));
        if (!changed.isEmpty()) {
            issues.reviews.add("이미 확정된 행정동·법정동 행이 바뀌었습니다(시작일·끝난 유효기간·이름) " + changed.size()
                    + "건, 예: " + examples(changed));
        }
    }

    private static <T> List<String> changedSettledRows(List<T> previous, List<T> current, Function<T, String> code,
            Function<T, Validity> validity, Function<T, List<String>> names) {
        Map<String, T> before = previous.stream()
                .collect(Collectors.toMap(code, Function.identity(), (first, duplicate) -> first));
        List<String> changed = new ArrayList<>();
        for (T row : current) {
            T old = before.get(code.apply(row));
            if (old == null) {
                continue;
            }
            Validity was = validity.apply(old);
            Validity now = validity.apply(row);
            boolean settledEndChanged = was.toExclusive() != null && !was.toExclusive().equals(now.toExclusive());
            if (!was.from().equals(now.from()) || settledEndChanged || !names.apply(old).equals(names.apply(row))) {
                changed.add(code.apply(row));
            }
        }
        changed.sort(null);
        return changed;
    }

    private static <T> long countEmpty(List<T> rows, Function<T, Validity> validity) {
        return rows.stream().map(validity).filter(Validity::isEmpty).count();
    }

    private static long countActive(List<AdminDong> rows, LocalDate asOf) {
        return rows.stream().filter(row -> row.validity().isValidOn(asOf)).count();
    }

    private static String examples(List<String> values) {
        return values.stream().limit(EXAMPLE_LIMIT).toList().toString();
    }

    /** 검사 중에만 쓰는 누적 버퍼. 밖으로는 불변인 {@link ValidationReport}만 나간다. */
    private static final class Issues {
        private final List<String> errors = new ArrayList<>();
        private final List<String> warnings = new ArrayList<>();
        private final List<String> reviews = new ArrayList<>();

        ValidationReport toReport() {
            return new ValidationReport(errors, warnings, reviews);
        }
    }
}
