package com.webter.domain.community.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum CommunityErrorCode implements ErrorCode {

	INVALID_IMAGE(HttpStatus.BAD_REQUEST, "COMMUNITY_400_01", "이미지를 확인할 수 없어요. 다시 올려 주세요."),
	INVALID_SURVEY_URL(HttpStatus.BAD_REQUEST, "COMMUNITY_400_02", "외부 설문 링크는 https 주소 하나만 넣을 수 있어요."),
	INVALID_BOARD_FIELD(HttpStatus.BAD_REQUEST, "COMMUNITY_400_03", "이 게시판에서는 쓸 수 없는 항목이에요."),
	INVALID_LAUNCH_SERVICE(HttpStatus.BAD_REQUEST, "COMMUNITY_400_04",
			"내가 관리하는 공개·운영 중 서비스만 출시 서비스로 고를 수 있어요."),

	RESTRICTED(HttpStatus.FORBIDDEN, "COMMUNITY_403_01", "지금은 이용할 수 없는 계정이에요."),
	NOT_AUTHOR(HttpStatus.FORBIDDEN, "COMMUNITY_403_02", "작성자만 할 수 있어요."),
	ATTACHMENT_FORBIDDEN(HttpStatus.FORBIDDEN, "COMMUNITY_403_03", "이 첨부를 제거할 권한이 없어요."),

	POST_NOT_FOUND(HttpStatus.NOT_FOUND, "COMMUNITY_404_01", "게시글을 찾을 수 없어요."),
	OPINION_NOT_FOUND(HttpStatus.NOT_FOUND, "COMMUNITY_404_02", "의견을 찾을 수 없어요."),
	ATTACHMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "COMMUNITY_404_03", "첨부한 서비스를 찾을 수 없어요."),
	SERVICE_NOT_FOUND(HttpStatus.NOT_FOUND, "COMMUNITY_404_04", "공개된 서비스를 찾을 수 없어요."),

	SELF_REACTION(HttpStatus.CONFLICT, "COMMUNITY_409_01", "내 글에는 할 수 없어요."),
	POST_COOLDOWN(HttpStatus.TOO_MANY_REQUESTS, "COMMUNITY_429_01", "게시글은 10초에 한 번만 올릴 수 있어요. 잠시 후 다시 올려 주세요."),
	POLL_LOCKED_EDIT(HttpStatus.CONFLICT, "COMMUNITY_409_03", "투표가 시작된 뒤에는 제목·본문·이미지를 바꿀 수 없어요."),
	POLL_CLOSED(HttpStatus.CONFLICT, "COMMUNITY_409_04", "투표가 종료되었어요."),
	WRONG_BOARD(HttpStatus.CONFLICT, "COMMUNITY_409_05", "이 게시판에서는 할 수 없는 동작이에요."),
	OPINION_DISABLED(HttpStatus.CONFLICT, "COMMUNITY_409_06", "이 글은 지금 의견을 받지 않아요."),
	ATTACH_LIMIT(HttpStatus.CONFLICT, "COMMUNITY_409_07", "한 글에 내가 첨부할 수 있는 서비스는 최대 3개예요."),
	ATTACH_DUPLICATE(HttpStatus.CONFLICT, "COMMUNITY_409_08", "이미 이 글에 첨부된 서비스예요."),
	LAUNCH_ALREADY_SENT(HttpStatus.CONFLICT, "COMMUNITY_409_09", "이 글의 출시 알림은 이미 발송했어요."),
	LAUNCH_CLOSED(HttpStatus.CONFLICT, "COMMUNITY_409_10", "출시 알림이 발송된 글은 새로 신청할 수 없어요."),
	LAUNCH_RECIPIENTS_CHANGED(HttpStatus.CONFLICT, "COMMUNITY_409_11", "수신 인원이 바뀌었어요. 다시 확인해 주세요."),
	ANSWERED_DELETE(HttpStatus.CONFLICT, "COMMUNITY_409_12", "공식 답변이 달린 건의는 삭제할 수 없어요."),
	POLL_DISABLED(HttpStatus.CONFLICT, "COMMUNITY_409_14", "이 글에는 투표가 없어요."),
	OPINION_MODERATED(HttpStatus.CONFLICT, "COMMUNITY_409_13", "운영 검토로 숨겨진 의견은 바꿀 수 없어요.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
