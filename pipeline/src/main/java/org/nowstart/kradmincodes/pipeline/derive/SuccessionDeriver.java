package org.nowstart.kradmincodes.pipeline.derive;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toSet;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.nowstart.kradmincodes.model.AdminDong;
import org.nowstart.kradmincodes.model.Level;
import org.nowstart.kradmincodes.model.Succession;
import org.nowstart.kradmincodes.model.SuccessionMethod;
import org.nowstart.kradmincodes.pipeline.PipelineException;

/**
 * 말소된 행정동 코드마다 같은 날 생긴 후계 코드를 찾는다.
 *
 * <p>상위 단위부터 차례로 푼다. 후보는 말소일에 생긴 같은 단위 코드 중 시군구명·읍면동명이 같고, 상위 단위 코드가 같거나 상위
 * 단위가 그날 그 코드로 이어진 것이다. 그래서 같은 날 다른 시도에 생긴 같은 이름의 구(인천 동구 ↔ 전남광주 동구)는 잇지
 * 않는다. 후보가 여럿이면 시도명이 같은 것으로 좁힌다(출장소는 이름이 시도명 열에 있다). 그래도 하나가 아니면 미해결로 남긴다.
 *
 * <p>시도 단위는 명칭 자체가 바뀌므로(강원도 → 강원특별자치도) 이름을 비교하지 않고, 말소일에 생긴 시도가 정확히 하나면 그리로
 * 잇는다. 여러 시도가 같은 날 하나로 합쳐지면(광주·전남 → 전남광주통합특별시) 각각 그리로 이어진다.
 *
 * <p>구 자체가 말소되고 새 구가 생기면(인천 서구 → 서해구·검단구) 시군구명이 달라 위 규칙으로는 잇지 못한다. 그때는 같은
 * 시도에서 말소일에 생긴 구 아래에, 같은 날 생긴 같은 이름의 읍면동이 정확히 하나면 그리로 잇는다. 이미 있던 구 아래의 같은
 * 이름 읍면동은 다른 곳일 수 있어서 후보로 보지 않는다. 시는 그대로이고 일반구만 생긴 경우(부천시 → 원미구 등)는 동 경계도
 * 다시 그어지는 일이 많아(광역동 중동 → 중동·중1동~중4동) 잇지 않는다. 구 자체의 연결과 이런 경우는 overrides로 넣는다.
 *
 * <p>시도를 옮긴 경우(군위군 경북 → 대구)는 자동으로 잇지 않는다. 시군구 한 줄만 overrides로 넣으면 그 아래 읍면동은 상위
 * 연결을 따라 자동으로 이어진다. overrides는 원천과 맞아야 한다: from_code는 말소된 코드, effective_date는 그 말소일,
 * to_code는 원천에 있는 코드.
 */
public final class SuccessionDeriver {

    private static final List<Level> LEVELS_TOP_DOWN =
            List.of(Level.SIDO, Level.SIGUNGU, Level.EUPMYEONDONG, Level.RI);

    private final LocalDate guaranteedFrom;

    /** @param guaranteedFrom 이 날짜 이후 말소분만 미해결로 보고한다 */
    public SuccessionDeriver(LocalDate guaranteedFrom) {
        this.guaranteedFrom = Objects.requireNonNull(guaranteedFrom, "guaranteedFrom");
    }

    public DerivationResult derive(List<AdminDong> rows, List<SuccessionOverride> overrides) {
        Map<String, List<SuccessionOverride>> manual =
                overrides.stream().collect(groupingBy(SuccessionOverride::fromCode));
        requireOverridesMatchSource(rows, overrides);
        Map<LocalDate, List<AdminDong>> createdOn = rows.stream()
                .filter(row -> !row.validity().isEmpty())
                .collect(groupingBy(row -> row.validity().from()));
        Map<LocalDate, Set<String>> districtsAbolishedOn = rows.stream()
                .filter(row -> row.level() == Level.SIGUNGU && isAbolished(row))
                .collect(groupingBy(row -> row.validity().toExclusive(),
                        Collectors.mapping(row -> row.code().substring(0, ParentLinks.SIGUNGU_PREFIX), toSet())));

        List<Succession> successions = new ArrayList<>();
        List<Unresolved> unresolved = new ArrayList<>();
        for (Level level : LEVELS_TOP_DOWN) {
            ParentLinks parents = ParentLinks.of(level, successions);
            for (AdminDong row : rows) {
                if (row.level() == level && isAbolished(row)) {
                    deriveRow(row, manual.get(row.code()), createdOn, districtsAbolishedOn, parents, successions,
                            unresolved);
                }
            }
        }
        return new DerivationResult(successions, unresolved);
    }

    private void deriveRow(
            AdminDong row,
            List<SuccessionOverride> rowOverrides,
            Map<LocalDate, List<AdminDong>> createdOn,
            Map<LocalDate, Set<String>> districtsAbolishedOn,
            ParentLinks parents,
            List<Succession> successions,
            List<Unresolved> unresolved) {
        if (rowOverrides != null) {
            rowOverrides.stream()
                    .filter(SuccessionOverride::hasSuccessor)
                    .map(o -> new Succession(o.fromCode(), o.toCode(), o.effectiveDate(), SuccessionMethod.MANUAL))
                    .forEach(successions::add);
            return;
        }
        LocalDate abolishedOn = row.validity().toExclusive();
        List<AdminDong> createdSameDay = createdOn.getOrDefault(abolishedOn, List.of());
        Set<String> abolishedDistricts = districtsAbolishedOn.getOrDefault(abolishedOn, Set.of());
        findSuccessor(row, createdSameDay, parents)
                .or(() -> findUnderNewDistrict(row, createdSameDay, abolishedDistricts))
                .ifPresentOrElse(
                        successor -> successions.add(
                                new Succession(row.code(), successor.code(), abolishedOn, SuccessionMethod.NAME_MATCH)),
                        () -> {
                            if (!abolishedOn.isBefore(guaranteedFrom)) {
                                unresolved.add(Unresolved.of(row));
                            }
                        });
    }

    private static Optional<AdminDong> findSuccessor(
            AdminDong row, List<AdminDong> createdSameDay, ParentLinks parents) {
        LocalDate date = row.validity().toExclusive();
        List<AdminDong> candidates = createdSameDay.stream()
                .filter(c -> c.level() == row.level() && !c.code().equals(row.code()))
                .filter(c -> row.level() == Level.SIDO
                        || (sameNames(row, c) && parents.allows(row.code(), c.code(), date)))
                .toList();
        if (candidates.size() > 1) {
            candidates = candidates.stream().filter(c -> c.sido().equals(row.sido())).toList();
        }
        return candidates.size() == 1 ? Optional.of(candidates.get(0)) : Optional.empty();
    }

    /** 속한 구가 그날 말소되어 동이 새 구 아래로 옮겨진 경우. 같은 시도, 같은 이름, 후보가 정확히 하나일 때만 잇는다. */
    private static Optional<AdminDong> findUnderNewDistrict(
            AdminDong row, List<AdminDong> createdSameDay, Set<String> abolishedDistricts) {
        String district = row.code().substring(0, ParentLinks.SIGUNGU_PREFIX);
        if (row.level() != Level.EUPMYEONDONG || !abolishedDistricts.contains(district)) {
            return Optional.empty();
        }
        Set<String> newDistricts = createdSameDay.stream()
                .filter(c -> c.level() == Level.SIGUNGU)
                .map(c -> c.code().substring(0, ParentLinks.SIGUNGU_PREFIX))
                .collect(toSet());
        String sido = row.code().substring(0, ParentLinks.SIDO_PREFIX);
        List<AdminDong> candidates = createdSameDay.stream()
                .filter(c -> c.level() == Level.EUPMYEONDONG && c.dong().equals(row.dong()))
                .filter(c -> c.code().startsWith(sido) && !c.code().startsWith(district))
                .filter(c -> sameCityIfBothKnown(row.sigungu(), c.sigungu()))
                .filter(c -> newDistricts.contains(c.code().substring(0, ParentLinks.SIGUNGU_PREFIX)))
                .toList();
        return candidates.size() == 1 ? Optional.of(candidates.get(0)) : Optional.empty();
    }

    /**
     * 옛 구와 새 구가 둘 다 "시 구" 꼴(성남시 수정구)이면 같은 시여야 한다. 다른 시의 새 구에 같은 이름 동이 있어도 잇지 않게 한다.
     * 한쪽이라도 시 이름이 없으면(광역시 자치구, 군 → 시 통합) 비교하지 않는다.
     */
    private static boolean sameCityIfBothKnown(String oldSigungu, String newSigungu) {
        int oldSpace = oldSigungu.indexOf(' ');
        int newSpace = newSigungu.indexOf(' ');
        return oldSpace < 0 || newSpace < 0
                || oldSigungu.substring(0, oldSpace).equals(newSigungu.substring(0, newSpace));
    }

    private static boolean sameNames(AdminDong a, AdminDong b) {
        return a.sigungu().equals(b.sigungu()) && a.dong().equals(b.dong());
    }

    private static boolean isAbolished(AdminDong row) {
        return row.validity().toExclusive() != null && !row.validity().isEmpty();
    }

    private static void requireOverridesMatchSource(List<AdminDong> rows, List<SuccessionOverride> overrides) {
        Map<String, AdminDong> byCode = rows.stream()
                .collect(Collectors.toMap(AdminDong::code, Function.identity(), (first, duplicate) -> first));
        List<String> problems = new ArrayList<>();
        for (SuccessionOverride override : overrides) {
            AdminDong from = byCode.get(override.fromCode());
            if (from == null || !isAbolished(from)) {
                problems.add(override.fromCode() + ": 원천에서 말소된 행정동 코드가 아님");
                continue;
            }
            LocalDate abolishedOn = from.validity().toExclusive();
            if (!override.effectiveDate().equals(abolishedOn)) {
                problems.add(override.fromCode() + ": effective_date " + override.effectiveDate()
                        + "가 말소일 " + abolishedOn + "과 다름");
            }
            AdminDong to = override.hasSuccessor() ? byCode.get(override.toCode()) : null;
            if (override.hasSuccessor() && to == null) {
                problems.add(override.toCode() + ": 원천에 없는 to_code");
            } else if (to != null && !to.validity().isValidOn(override.effectiveDate())) {
                problems.add(override.toCode() + ": to_code가 effective_date " + override.effectiveDate() + "에 유효하지 않음");
            }
        }
        overrides.stream().collect(groupingBy(SuccessionOverride::fromCode)).forEach((from, sameFrom) -> {
            if (sameFrom.stream().anyMatch(SuccessionOverride::hasSuccessor)
                    && sameFrom.stream().anyMatch(o -> !o.hasSuccessor())) {
                problems.add(from + ": 후계 없음 줄과 후계 있는 줄이 섞여 있음");
            }
        });
        if (!problems.isEmpty()) {
            throw new PipelineException("overrides가 원천과 맞지 않습니다: " + problems);
        }
    }

    /** 상위 단위 코드(앞자리)가 어느 날 어디로 이어졌는지. 상위가 없으면(시도) 무엇이든 허용한다. */
    private record ParentLinks(int prefixLength, Set<String> links) {

        private static final int SIDO_PREFIX = 2;
        private static final int SIGUNGU_PREFIX = 5;
        private static final int EUPMYEONDONG_PREFIX = 8;

        static ParentLinks of(Level level, List<Succession> successions) {
            if (level == Level.SIDO) {
                return new ParentLinks(0, Set.of());
            }
            Level parent = switch (level) {
                case SIGUNGU -> Level.SIDO;
                case EUPMYEONDONG -> Level.SIGUNGU;
                default -> Level.EUPMYEONDONG;
            };
            int length = switch (parent) {
                case SIDO -> SIDO_PREFIX;
                case SIGUNGU -> SIGUNGU_PREFIX;
                default -> EUPMYEONDONG_PREFIX;
            };
            Set<String> links = successions.stream()
                    .filter(s -> Level.of(s.fromCode()) == parent)
                    .map(s -> key(s.fromCode().substring(0, length), s.toCode().substring(0, length), s.effectiveDate()))
                    .collect(toSet());
            return new ParentLinks(length, Set.copyOf(links));
        }

        boolean allows(String fromCode, String toCode, LocalDate date) {
            if (prefixLength == 0) {
                return true;
            }
            String from = fromCode.substring(0, prefixLength);
            String to = toCode.substring(0, prefixLength);
            return from.equals(to) || links.contains(key(from, to, date));
        }

        private static String key(String from, String to, LocalDate date) {
            return from + ">" + to + "@" + date;
        }
    }
}
