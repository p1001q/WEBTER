package com.webter.domain.savedfolder.exception;

import com.webter.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum FolderErrorCode implements ErrorCode {

	INVALID_NAME(HttpStatus.BAD_REQUEST, "FOLDER_400_01", "폴더 이름은 1~30자로 입력해 주세요."),
	INVALID_MOVE(HttpStatus.BAD_REQUEST, "FOLDER_400_02", "폴더는 최대 3단계이며 자기 자신이나 하위 폴더로 옮길 수 없습니다."),
	NOT_FOUND(HttpStatus.NOT_FOUND, "FOLDER_404_01", "폴더를 찾을 수 없습니다."),
	FOLDER_LIMIT(HttpStatus.CONFLICT, "FOLDER_409_01", "폴더는 하위 폴더를 포함해 최대 100개까지 만들 수 있습니다."),
	NAME_DUPLICATED(HttpStatus.CONFLICT, "FOLDER_409_02", "같은 위치에 같은 이름의 폴더가 있습니다."),
	ITEM_DUPLICATED(HttpStatus.CONFLICT, "FOLDER_409_03", "이미 이 폴더에 담긴 서비스입니다."),
	NOT_SAVED(HttpStatus.CONFLICT, "FOLDER_409_04", "저장한 서비스만 폴더에 담을 수 있습니다."),
	COPY_LIMIT(HttpStatus.CONFLICT, "FOLDER_409_05", "컬렉션 한도를 넘어 복사할 수 없습니다. 폴더나 컬렉션을 조정해 주세요.");

	private final HttpStatus status;
	private final String code;
	private final String message;

}
