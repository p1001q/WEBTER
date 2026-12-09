package com.webter.domain.servicenews.dto;

/** 내가 이 서비스의 새소식 알림을 받고 있는지. 구독자 수나 명단은 어디에도 내지 않는다 */
public record ServiceNewsStatus(boolean subscribed) {
}
