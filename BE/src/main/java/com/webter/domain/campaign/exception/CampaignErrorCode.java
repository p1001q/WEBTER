package com.webter.domain.campaign.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum CampaignErrorCode implements ErrorCode {

	INVALID_INPUT(HttpStatus.BAD_REQUEST, "CAMPAIGN_400_01", "캠페인 이름(최대 50자)·홍보 채널·종료 시각·QR 코드 만료일을 확인해 주세요."),
	TEAM_NOT_SUPPORTED(HttpStatus.FORBIDDEN, "CAMPAIGN_403_01", "팀 소유 서비스·컬렉션에는 캠페인을 만들 수 없습니다."),
	ADMIN_DISABLED(HttpStatus.FORBIDDEN, "CAMPAIGN_403_02", "운영 정책에 따라 비활성화되어 다시 켤 수 없습니다."),
	NOT_FOUND(HttpStatus.NOT_FOUND, "CAMPAIGN_404_01", "캠페인을 찾을 수 없습니다."),
	LIMIT(HttpStatus.CONFLICT, "CAMPAIGN_409_01", "한 서비스·컬렉션에는 진행 중인 캠페인을 최대 20개까지 만들 수 있습니다."),
	ENDED(HttpStatus.CONFLICT, "CAMPAIGN_409_02", "종료된 캠페인은 다시 활성화할 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
