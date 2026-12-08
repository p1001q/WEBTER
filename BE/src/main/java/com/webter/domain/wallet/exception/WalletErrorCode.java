package com.webter.domain.wallet.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum WalletErrorCode implements ErrorCode {

	INVALID_INPUT(HttpStatus.BAD_REQUEST, "WALLET_400_01", "요청 값을 확인해 주세요."),
	AMOUNT_MISMATCH(HttpStatus.BAD_REQUEST, "WALLET_400_02", "결제 금액이 주문과 일치하지 않아 승인하지 않았습니다."),
	PAYMENT_FAILED(HttpStatus.BAD_REQUEST, "WALLET_400_03", "결제가 승인되지 않았습니다."),
	TEST_ACCOUNT_REQUIRED(HttpStatus.FORBIDDEN, "WALLET_403_01", "승인된 테스트 계정만 사용할 수 있습니다."),
	NOT_OWNER(HttpStatus.FORBIDDEN, "WALLET_403_02", "관리 권한이 있는 공개·운영 중인 서비스만 하입할 수 있습니다."),
	CHARGE_DISABLED(HttpStatus.SERVICE_UNAVAILABLE, "WALLET_503_01", "테스트 결제를 사용할 수 없는 환경입니다."),
	NOT_FOUND(HttpStatus.NOT_FOUND, "WALLET_404_01", "대상을 찾을 수 없습니다."),
	INSUFFICIENT(HttpStatus.CONFLICT, "WALLET_409_01", "웹전 잔액이 부족합니다."),
	ORDER_CLOSED(HttpStatus.CONFLICT, "WALLET_409_02", "이미 종료된 주문입니다."),
	ORDER_KEY_MISMATCH(HttpStatus.CONFLICT, "WALLET_409_03", "주문에 연결된 결제 정보와 다릅니다."),
	NOT_CANCELABLE(HttpStatus.CONFLICT, "WALLET_409_04", "이 주문으로 지급된 웹전을 이미 사용해 취소할 수 없습니다."),
	NOT_ON_SALE(HttpStatus.CONFLICT, "WALLET_409_05", "지금은 판매하지 않는 상품입니다."),
	PAYMENT_PENDING(HttpStatus.SERVICE_UNAVAILABLE, "WALLET_503_02", "결제 결과를 확인하지 못했습니다. 잠시 후 다시 확인해 주세요."),
	HYPE_NOT_ELIGIBLE(HttpStatus.CONFLICT, "WALLET_409_06", "공개되어 있고 운영 중인 서비스만 하입할 수 있습니다."),
	HYPE_SUSPENDED_OWNER(HttpStatus.CONFLICT, "WALLET_409_07", "이용이 제한된 계정의 서비스는 하입할 수 없습니다."),
	REPORT_LIMIT(HttpStatus.TOO_MANY_REQUESTS, "WALLET_429_01", "기간제 이용권으로는 하루에 새 리포트를 10개까지 만들 수 있습니다."),
	PASS_REQUIRED(HttpStatus.FORBIDDEN, "WALLET_403_03", "테스트 모드에서는 분석 이용권이 필요합니다."),
	REPORT_IN_PROGRESS(HttpStatus.CONFLICT, "WALLET_409_09", "같은 조건의 리포트를 만드는 중입니다. 잠시 후 다시 시도해 주세요."),
	SELF_REVOKE_REJECTED(HttpStatus.CONFLICT, "WALLET_409_08", "회수할 웹전이 부족해 회수하지 않았습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
