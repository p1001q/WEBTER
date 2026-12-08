package com.webter.domain.policy;

import static org.assertj.core.api.Assertions.assertThat;

import com.webter.DomainFixtureTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 가입 연령을 만 18세로 올린 약관 버전(V54)과 AI 기능 공개 설정(V55)이 마이그레이션 결과로 들어 있는지 확인한다.
class AgePolicyMigrationTests extends DomainFixtureTest {

	@Autowired JdbcTemplate jdbc;

	String latest(String type) {
		return jdbc.queryForObject(
				"select content from policy_documents where document_type = ? order by policy_document_id desc limit 1",
				String.class, type);
	}

	@Test
	void currentTermsRequireAge18() {
		String terms = latest("TERMS");
		assertThat(terms).contains("만 18세 이상이어야 합니다").doesNotContain("14세");
	}

	@Test
	void currentPrivacyPolicyExcludesMinorsAndDiscloses_externalAiTransfer() {
		String privacy = latest("PRIVACY");
		assertThat(privacy).contains("만 18세 미만은 회원으로 가입할 수 없으며").contains("## 8. 미성년자의 개인정보")
				.contains("Google Gemini").contains("누비 대화 원문을 서버에 저장하지 않습니다").doesNotContain("14세");
		// 앞선 방침 항목(외부 운영 분석 안내)이 그대로 남아 있다
		assertThat(privacy).contains("외부 운영 분석(Google Analytics·Microsoft Clarity)");
	}

	@Test
	void currentAgeConfirmationIs18() {
		assertThat(latest("AGE_CONFIRMATION")).contains("만 18세 이상입니다").doesNotContain("14세");
	}

	@Test
	void previousVersionsAreKeptForExistingConsents() {
		Integer kept = jdbc.queryForObject(
				"select count(*) from policy_documents where document_type in ('TERMS','PRIVACY','AGE_CONFIRMATION') and content like '%14세%'",
				Integer.class);
		assertThat(kept).isGreaterThanOrEqualTo(3);
	}

	@Test
	void aiIsOpenToAllMembersByMigration() {
		assertThat(jdbc.queryForObject("select ai_enabled from ai_settings where settings_id = 1", Boolean.class)).isTrue();
		assertThat(jdbc.queryForObject("select allowlist_only from ai_settings where settings_id = 1", Boolean.class)).isFalse();
	}
}
