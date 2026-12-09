package com.webter.domain.collection.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum CollectionErrorCode implements ErrorCode {

	INVALID_INPUT(HttpStatus.BAD_REQUEST, "COLLECTION_400_01", "컬렉션 제목·소개·설명·이미지를 확인해 주세요."),
	PUBLISH_NEEDS_SERVICE(HttpStatus.BAD_REQUEST, "COLLECTION_400_02", "처음 공개하려면 서비스를 1개 이상 담아야 합니다."),
	INVALID_NODE_MOVE(HttpStatus.BAD_REQUEST, "COLLECTION_400_03", "분류는 최대 3단계이며 자기 자신이나 하위 분류로 옮길 수 없습니다."),
	FORBIDDEN_ACTION(HttpStatus.FORBIDDEN, "COLLECTION_403_01", "이 컬렉션을 관리할 권한이 없습니다."),
	MODERATED(HttpStatus.FORBIDDEN, "COLLECTION_403_02", "운영진이 숨긴 컬렉션은 공개로 바꿀 수 없습니다."),
	CANNOT_LIKE(HttpStatus.FORBIDDEN, "COLLECTION_403_03", "자기 컬렉션나 소속 팀의 컬렉션에는 좋아요할 수 없습니다."),
	CANNOT_SAVE(HttpStatus.FORBIDDEN, "COLLECTION_403_04", "자기 컬렉션나 소속 팀의 관리 컬렉션은 저장할 수 없습니다."),
	NOT_FOUND(HttpStatus.NOT_FOUND, "COLLECTION_404_01", "컬렉션을 찾을 수 없습니다."),
	NODE_OR_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "COLLECTION_404_02", "분류 또는 포함 서비스를 찾을 수 없습니다."),
	COLLECTION_LIMIT(HttpStatus.CONFLICT, "COLLECTION_409_01", "오늘 만들 수 있는 컬렉션 수(50개)를 넘었습니다. 내일 다시 만들어 주세요."),
	ITEM_LIMIT(HttpStatus.CONFLICT, "COLLECTION_409_02", "한 컬렉션에는 서비스를 최대 200개까지 담을 수 있습니다."),
	ITEM_DUPLICATED(HttpStatus.CONFLICT, "COLLECTION_409_03", "이미 이 컬렉션에 담긴 서비스입니다."),
	NODE_LIMIT(HttpStatus.CONFLICT, "COLLECTION_409_04", "분류는 한 컬렉션에 최대 50개입니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
