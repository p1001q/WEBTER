package com.webter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 기본 데이터: 사용 중인 카테고리 6개(V12 개편 후)와 약관·확인 문구 4종이 들어가는지 확인한다
class SeedDataTests extends IntegrationTest {

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void categoriesFollowPolicyOrder() {
		List<String> names = jdbc.queryForList("SELECT name FROM categories WHERE is_active ORDER BY sort_order",
				String.class);

		assertThat(names).containsExactly("놀이", "창작", "생활", "학습", "도구", "기타");
	}

	@Test
	void everyPolicyDocumentTypeHasADraft() {
		List<String> types = jdbc.queryForList(
				"SELECT document_type FROM policy_documents WHERE version = 'draft-1' ORDER BY document_type",
				String.class);

		assertThat(types).containsExactly("AGE_CONFIRMATION", "ANALYTICS_OPTIONAL", "PRIVACY", "SERVICE_REGISTRATION", "TERMS");
	}

	@Test
	void draftsHaveContentAndNoEffectiveDate() {
		Integer invalid = jdbc.queryForObject(
				"SELECT count(*) FROM policy_documents WHERE btrim(content) = '' OR effective_at IS NOT NULL",
				Integer.class);

		assertThat(invalid).isZero();
	}

	@Test
	void seedDoesNotContainPersonalEmail() {
		Integer withEmail = jdbc.queryForObject(
				"SELECT count(*) FROM policy_documents WHERE content ~ '[A-Za-z0-9._-]+@[A-Za-z0-9.-]+'",
				Integer.class);

		assertThat(withEmail).isZero();
	}

}
