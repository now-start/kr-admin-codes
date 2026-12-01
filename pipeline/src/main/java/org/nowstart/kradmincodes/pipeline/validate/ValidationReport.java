package org.nowstart.kradmincodes.pipeline.validate;

import java.util.List;

/**
 * 검증 결과.
 *
 * <ul>
 *   <li>{@code errors}: 하나라도 있으면 데이터를 쓰지 않는다.
 *   <li>{@code warnings}: 데이터에 원래 있는 품질 문제. 기록만 하고 데이터는 그대로 갱신한다.
 *   <li>{@code reviews}: 원천은 정상으로 보이지만 변화가 커서 사람이 확인해야 하는 것. 데이터는 쓰되 갱신 PR을 자동으로 머지하지 않는다.
 * </ul>
 */
public record ValidationReport(List<String> errors, List<String> warnings, List<String> reviews) {

    public ValidationReport {
        errors = List.copyOf(errors);
        warnings = List.copyOf(warnings);
        reviews = List.copyOf(reviews);
    }

    public boolean hasErrors() {
        return !errors.isEmpty();
    }
}
