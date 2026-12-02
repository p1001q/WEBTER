package com.webter.domain.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.webter.domain.user.dto.LinkRequest;
import com.webter.global.exception.BusinessException;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

// 프로필 링크 입력 판정(FE의 linkCheck와 같은 경계 케이스)
class ProfileLinksTests {

	static Stream<Arguments> accepted() {
		return Stream.of(
				Arguments.of("github", "github.com/maker", "https://github.com/maker"),
				Arguments.of("github", "  https://GitHub.com/maker/repo  ", "https://GitHub.com/maker/repo"),
				Arguments.of("github", "\t\nhttps://www.github.com/maker\r\n", "https://www.github.com/maker"),
				Arguments.of("github", "http://github.com:80/maker", "http://github.com:80/maker"),
				Arguments.of("github", "https://github.com:443/maker", "https://github.com:443/maker"),
				Arguments.of("github", "https://github.com/maker/a.b/c", "https://github.com/maker/a.b/c"),
				Arguments.of("github", "https://github.com/maker?tab=repositories", "https://github.com/maker?tab=repositories"),
				Arguments.of("instagram", "instagram.com/maker.01", "https://instagram.com/maker.01"),
				Arguments.of("velog", "velog.io/@maker/posts", "https://velog.io/@maker/posts"),
				Arguments.of("notion", "team.notion.site", "https://team.notion.site"),
				Arguments.of("notion", "https://team.notion.site/a%20b-1", "https://team.notion.site/a%20b-1"),
				Arguments.of("tistory", "maker-1.tistory.com", "https://maker-1.tistory.com"),
				Arguments.of("naver_blog", "blog.naver.com/maker_1/", "https://blog.naver.com/maker_1/"));
	}

	static Stream<Arguments> rejected() {
		return Stream.of(
				// 점 구간(퍼센트 인코딩·이중 인코딩 포함)
				Arguments.of("github", "https://github.com/maker/%2e%2e/"),
				Arguments.of("github", "https://github.com/maker/%2E%2E/x"),
				Arguments.of("github", "https://github.com/maker/../x"),
				Arguments.of("github", "https://github.com/maker/./x"),
				Arguments.of("github", "https://github.com/maker/%2e/x"),
				Arguments.of("github", "https://github.com/maker/%252e%252e/x"),
				Arguments.of("github", "https://github.com/maker/.%2e/x"),
				Arguments.of("notion", "https://team.notion.site/a/%2e%2e/b"),
				Arguments.of("github", "https://github.com/%2e%2e/maker"),
				// 공백·제어문자·유니코드 공백
				Arguments.of("github", " github.com/maker"),
				Arguments.of("github", "github.com/maker "),
				Arguments.of("github", "github.com/ma ker"),
				Arguments.of("github", "github.com/ma\tker"),
				Arguments.of("github", "github.com/maker\u0000"),
				Arguments.of("github", "　github.com/maker"),
				Arguments.of("github", "github.com/maker​"),
				Arguments.of("notion", "https://team.notion.site/a b"),
				// 스킴·유저정보·포트
				Arguments.of("github", "javascript:alert(1)"),
				Arguments.of("github", "ftp://github.com/maker"),
				Arguments.of("github", "https://maker@github.com/maker"),
				Arguments.of("github", "https://github.com:8443/maker"),
				Arguments.of("github", "http://github.com:443/maker"),
				Arguments.of("github", "https://github.com:/maker"),
				// 유사 도메인·우회
				Arguments.of("github", "https://github.com.evil.example/maker"),
				Arguments.of("github", "https://evilgithub.com/maker"),
				Arguments.of("github", "https://github.com./maker"),
				Arguments.of("github", "https://github.com@evil.example/maker"),
				Arguments.of("github", "https://github.com%2eevil.example/maker"),
				Arguments.of("github", "https://github。com/maker"),
				Arguments.of("github", "https://github.com\\@evil.example/maker"),
				Arguments.of("github", "https://gıthub.com/maker"),
				Arguments.of("tistory", "https://tistory.com"),
				Arguments.of("tistory", "https://a.tistory.com.evil.example"),
				Arguments.of("notion", "https://team.notion.site.evil.example/p"),
				Arguments.of("github", "https://github.com/"),
				Arguments.of("github", "https://github.com/-/x%2f..%2f"),
				// 길이: 보완한 https:// 를 포함해 300자 초과
				Arguments.of("notion", "team.notion.site/" + "a".repeat(300 - "https://team.notion.site/".length() + 1)));
	}

	@ParameterizedTest
	@MethodSource("accepted")
	void acceptsAndNormalizes(String kind, String input, String stored) {
		assertThat(ProfileLinks.toMap(List.of(new LinkRequest(kind, input)))).containsEntry(kind, stored);
	}

	@ParameterizedTest
	@MethodSource("rejected")
	void rejects(String kind, String input) {
		assertThatThrownBy(() -> ProfileLinks.toMap(List.of(new LinkRequest(kind, input))))
			.isInstanceOf(BusinessException.class);
	}

	@org.junit.jupiter.api.Test
	void acceptsExactlyThreeHundredCharactersAfterSchemeIsAdded() {
		String path = "a".repeat(300 - "https://team.notion.site/".length());
		assertThat(ProfileLinks.toMap(List.of(new LinkRequest("notion", "team.notion.site/" + path)))
			.get("notion")).hasSize(300);
	}

}
