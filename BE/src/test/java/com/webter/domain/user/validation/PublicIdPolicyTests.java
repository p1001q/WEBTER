package com.webter.domain.user.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.webter.domain.user.validation.PublicIdPolicy.ChangeStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

// 공개 아이디 형식·정규화·변경 횟수 계산
class PublicIdPolicyTests {

	static final Instant NOW = Instant.parse("2026-12-02T00:00:00Z");

	@ParameterizedTest
	@ValueSource(strings = { "abc", "a.b", "Maker_01", "abcdefghijklmnopqrstuvwxyz0123", "user.name_1", "a_b", "1.2", "x__y" })
	void acceptsValid(String id) {
		assertThat(PublicIdPolicy.isValid(id)).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "ab", "abcdefghijklmnopqrstuvwxyz01234", ".abc", "abc.", "a..b", "___", "a b", "ab\n", "한글아이디", "a-b", "a@b",
			"ａｂｃ", "a b", "...", "._." })
	void rejectsInvalid(String id) {
		assertThat(PublicIdPolicy.isValid(id)).isFalse();
	}

	@Test
	void normalizesToLowerCase() {
		assertThat(PublicIdPolicy.normalize("Alice.01")).isEqualTo("alice.01");
		assertThat(PublicIdPolicy.normalize(null)).isNull();
	}

	@Test
	void noChangesLeavesTwo() {
		assertThat(PublicIdPolicy.changeStatus(List.of(), NOW)).isEqualTo(new ChangeStatus(2, null));
	}

	@Test
	void oneChangeLeavesOne() {
		assertThat(PublicIdPolicy.changeStatus(List.of(NOW.minus(Duration.ofDays(1))), NOW))
			.isEqualTo(new ChangeStatus(1, null));
	}

	@Test
	void twoChangesInsideWindowLeaveNoneAndPointToOldestPlus14Days() {
		Instant first = NOW.minus(Duration.ofDays(10));
		Instant second = NOW.minus(Duration.ofDays(2));
		assertThat(PublicIdPolicy.changeStatus(List.of(second, first), NOW))
			.isEqualTo(new ChangeStatus(0, first.plus(Duration.ofDays(14))));
	}

	@Test
	void changesOlderThanFourteenDaysAreNotCounted() {
		assertThat(PublicIdPolicy.changeStatus(List.of(NOW.minus(Duration.ofDays(15)), NOW.minus(Duration.ofDays(20))), NOW))
			.isEqualTo(new ChangeStatus(2, null));
		// 정확히 14일 전은 이미 창에서 빠진다
		assertThat(PublicIdPolicy.changeStatus(List.of(NOW.minus(Duration.ofDays(14)), NOW.minus(Duration.ofDays(1))), NOW))
			.isEqualTo(new ChangeStatus(1, null));
	}

}
