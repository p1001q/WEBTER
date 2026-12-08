package com.webter.domain.wallet.service;

/** 토스페이먼츠 결제 승인·조회·취소 호출. 테스트에서는 이 인터페이스를 대체해 외부 호출 없이 시험한다. */
public interface TossPaymentsClient {

	/** 토스가 돌려준 결제 정보 중 검증에 쓰는 값. */
	record Payment(String paymentKey, String orderId, String status, long totalAmount) {
	}

	/** 토스가 요청을 명확히 거절했다(재시도해도 같은 결과). code는 토스 오류 코드다. */
	class Rejected extends RuntimeException {

		private final String code;

		public Rejected(String code, String message) {
			super(message);
			this.code = code;
		}

		public String code() {
			return code;
		}

	}

	/** 네트워크 장애·시간 초과·토스 서버 오류. 결과를 알 수 없으므로 같은 요청을 다시 보내 확인한다. */
	class Unavailable extends RuntimeException {

		public Unavailable(String message, Throwable cause) {
			super(message, cause);
		}

	}

	boolean enabled();

	Payment confirm(String paymentKey, String orderId, long amount, String idempotencyKey);

	Payment findByOrderId(String orderId);

	Payment cancel(String paymentKey, String reason, String idempotencyKey);

}
