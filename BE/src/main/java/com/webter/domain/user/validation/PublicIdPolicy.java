package com.webter.domain.user.validation;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 공개 아이디(회원 아이디, 이후 팀 공개 아이디)의 형식·정규화·변경 제한 규칙.
 * 형식은 3~30자의 영문·숫자·마침표·밑줄이고 마침표로 시작·끝날 수 없으며 연속될 수 없다. 영문·숫자가 하나는 있어야 한다.
 * 입력은 대소문자를 받되 소문자로 바꿔 저장·비교한다. 변경은 최근 14일 안에 최대 2회다(서버 시간 기준).
 */
public final class PublicIdPolicy {

	public static final int MAX_CHANGES = 2;

	public static final Duration CHANGE_WINDOW = Duration.ofDays(14);

	/** 입력 검사용(대소문자 허용). Bean Validation의 @Pattern에도 쓴다. */
	public static final String INPUT_REGEX = "^(?!\\.)(?!.*\\.\\.)(?!.*\\.$)(?=.*[A-Za-z0-9])[A-Za-z0-9._]{3,30}$";

	private static final Pattern INPUT = Pattern.compile(INPUT_REGEX);

	/** 남은 변경 횟수와, 횟수가 0일 때 다음에 바꿀 수 있는 시각(아니면 null) */
	public record ChangeStatus(int remaining, Instant nextChangeAt) {

		public static final ChangeStatus FULL = new ChangeStatus(MAX_CHANGES, null);

	}

	private PublicIdPolicy() {
	}

	/** 저장·중복 비교용 값. 소문자로 바꾼다. */
	public static String normalize(String raw) {
		return raw == null ? null : raw.toLowerCase(Locale.ROOT);
	}

	public static boolean isValid(String raw) {
		return raw != null && INPUT.matcher(raw).matches();
	}

	/**
	 * 변경 시각 목록(순서 무관)으로 남은 횟수를 계산한다. 14일이 지난 변경은 세지 않는다.
	 * 횟수가 0이면 가장 오래된 유효 변경 시각 + 14일이 다음 변경 가능 시각이다.
	 */
	public static ChangeStatus changeStatus(List<Instant> changes, Instant now) {
		Instant since = now.minus(CHANGE_WINDOW);
		List<Instant> recent = changes.stream().filter(at -> at.isAfter(since)).sorted().toList();
		int remaining = Math.max(0, MAX_CHANGES - recent.size());
		if (remaining > 0) {
			return new ChangeStatus(remaining, null);
		}
		// 가장 오래된 변경이 창에서 빠지면 한 번 더 바꿀 수 있다
		Instant oldest = recent.get(recent.size() - MAX_CHANGES);
		return new ChangeStatus(0, oldest.plus(CHANGE_WINDOW));
	}

}
