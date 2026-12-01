package com.webter.domain.user.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.webter.domain.user.dto.LinkRequest;
import com.webter.global.exception.BusinessException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

// FE와 같이 쓰는 링크 판정 케이스(url, kind, accepted). <LEN300>·<LEN301>은 https:// 를 보완한 길이가 300·301자가 되는 주소
class ProfileLinksSharedCasesTests {

	private static String expand(String url) {
		String prefix = "maker.notion.site/";
		if (url.equals("<LEN300>")) {
			return prefix + "a".repeat(300 - "https://".length() - prefix.length());
		}
		if (url.equals("<LEN301>")) {
			return prefix + "a".repeat(301 - "https://".length() - prefix.length());
		}
		return url;
	}

	@Test
	void everySharedCaseIsJudgedAsExpected() throws Exception {
		JsonNode cases;
		try (InputStream in = getClass().getResourceAsStream("/profile-link-cases.json")) {
			cases = new ObjectMapper().readTree(in);
		}
		List<String> mismatches = new ArrayList<>();
		for (JsonNode c : cases) {
			String url = expand(c.get("url").asText());
			boolean expected = c.get("accepted").asBoolean();
			boolean actual;
			try {
				ProfileLinks.toMap(List.of(new LinkRequest(c.get("kind").asText(), url)));
				actual = true;
			}
			catch (BusinessException e) {
				actual = false;
			}
			if (actual != expected) {
				mismatches.add((expected ? "수락 기대: " : "거절 기대: ") + c.get("kind").asText() + " "
						+ c.get("url").toString());
			}
		}
		assertThat(cases.size()).isGreaterThanOrEqualTo(87);
		assertThat(mismatches).isEmpty();
	}

}
