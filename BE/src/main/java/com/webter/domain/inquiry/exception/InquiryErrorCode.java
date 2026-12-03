package com.webter.domain.inquiry.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum InquiryErrorCode implements ErrorCode {

	ATTACH_LIMIT(HttpStatus.BAD_REQUEST, "INQUIRY_400_01", "첨부 이미지는 최대 3장까지 올릴 수 있어요."),
	ATTACH_INVALID(HttpStatus.BAD_REQUEST, "INQUIRY_400_02", "첨부 이미지를 확인할 수 없어요. 다시 올려 주세요."),
	USE_APPEAL(HttpStatus.FORBIDDEN, "INQUIRY_403_01", "제재 중인 계정은 제재 이의 제기 화면에서만 문의할 수 있어요."),
	NOT_FOUND(HttpStatus.NOT_FOUND, "INQUIRY_404_01", "문의를 찾을 수 없어요."),
	ANSWERED_LOCKED(HttpStatus.CONFLICT, "INQUIRY_409_01", "답변이 달린 문의는 바꾸거나 취소할 수 없어요. 새 문의를 등록해 주세요."),
	ALREADY_ANSWERED(HttpStatus.CONFLICT, "INQUIRY_409_02", "이미 답변한 문의예요."),
	APPEAL_NOT_ELIGIBLE(HttpStatus.CONFLICT, "INQUIRY_409_03", "이의 제기할 제재 내역이 없어요."),
	APPEAL_PENDING(HttpStatus.CONFLICT, "INQUIRY_409_04", "답변을 기다리는 이의 제기가 있어요. 답변을 받은 뒤에 다시 제출해 주세요."),
	DAILY_LIMIT(HttpStatus.TOO_MANY_REQUESTS, "INQUIRY_429_01", "오늘 등록할 수 있는 문의 수를 넘었어요. 내일 다시 시도해 주세요."),
	UPLOAD_LIMIT(HttpStatus.TOO_MANY_REQUESTS, "INQUIRY_429_02", "오늘 올릴 수 있는 문의 첨부 수를 넘었어요."),
	APPEAL_LIMIT(HttpStatus.TOO_MANY_REQUESTS, "INQUIRY_429_03", "이의 제기를 너무 자주 제출했어요. 잠시 뒤에 다시 시도해 주세요.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
