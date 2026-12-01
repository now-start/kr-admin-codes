package org.nowstart.kradmincodes.model;

/**
 * 옛 코드 → 새 코드 연결을 어떻게 얻었는지.
 *
 * <p>데이터(v1)에는 나중에 새 값이 추가될 수 있다. SDK는 자기가 모르는 값을 {@link #OTHER}로 읽어서, 오래된 SDK도 새 데이터로 계속 갱신된다.
 */
public enum SuccessionMethod {
    /** 말소일과 같은 날 생긴 같은 이름의 코드로 자동 도출. */
    NAME_MATCH,
    /** 변경내역 문서를 근거로 사람이 입력. */
    MANUAL,
    /** 이 버전이 모르는 방법(데이터에 새로 추가된 값). 데이터 파일에는 이 이름으로 쓰지 않는다. */
    OTHER
}
