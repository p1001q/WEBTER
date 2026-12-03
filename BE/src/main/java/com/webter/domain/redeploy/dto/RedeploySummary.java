package com.webter.domain.redeploy.dto;

/**
 * 서비스의 재배포 요청 현황. 요청자 명단은 어디에도 담지 않고 인원만 낸다.
 * stopped는 서비스가 지금 운영 중지인지, requestCount는 지금 운영 중지 기간의 유효한 요청 인원, viewerRequested는 내 요청 여부다.
 */
public record RedeploySummary(boolean stopped, long requestCount, boolean viewerRequested) {
}
